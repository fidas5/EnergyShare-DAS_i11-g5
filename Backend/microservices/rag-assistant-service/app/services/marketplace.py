"""Read current public listings directly from Marketplace, outside the LLM."""
import os
import re
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
from decimal import Decimal, InvalidOperation

import httpx
from flask import g, has_request_context


class MarketplaceUnavailable(RuntimeError):
    """The current inventory could not be verified."""


OFFER = re.compile(r"\b(?:offres?|offers?|(?:ال)?عروض|(?:ال)?عرض)\b", re.I)
REQUEST = re.compile(r"\b(?:demandes?|requests?|(?:ال)?طلبات|(?:ال)?طلب)\b", re.I)
LIVE = re.compile(
    r"\bquelles\s+sont\s+les\s+(?:offres|demandes)\s+à\s+|"
    r"\b(?:disponibles?|actives?|ouvertes?|actuelles?|liste|affiche|montre|moins chères?"
    r"|combien|how many|كم|available|open|active|current|list|show|cheapest|(?:ال)?متاح(?:ة)?|اعرض|(?:ال)?مفتوحة)\b", re.I
)
ZONE = re.compile(
    r"(?:\b(?:à|dans la zone|en zone|in|في)\s+|\bzone\s*[:=]\s*)"
    r"([^\W_][\w'’ -]{0,63}?)\s*[?؟.!]*$", re.I
)
LABELS = {
    "fr": ("Offres disponibles", "Demandes ouvertes", "Prix", "Prix maximal"),
    "en": ("Available offers", "Open requests", "Price", "Maximum price"),
    "ar": ("العروض المتاحة", "الطلبات المفتوحة", "السعر", "أقصى سعر"),
}


def listing_query(question):
    if re.search(r"\b(?:comment|pourquoi|how(?! many)|why|كيف|لماذا)\b", question, re.I):
        return None
    offer = OFFER.search(question)
    request = REQUEST.search(question)
    if not LIVE.search(question) or bool(offer) == bool(request):
        return None
    location = re.split(r"\s+(?:aujourd.hui|demain|today|tomorrow|اليوم|غدا|pour|for|page|entre|du|from|le \d{4}"
                        r"|à moins|moins de|under|below|au moins|at least|avec|à partir|à \d+|sous|max(?:imum)?"
                        r"|\d+[.,]?\d* ?(?:kwh|tnd))\b", question, maxsplit=1, flags=re.I)[0]
    zone = ZONE.search(location.strip(" ,"))
    return ("offers" if offer else "requests"), (zone[1].strip() if zone else None)


def filters(question, offers, zone):
    params = {"zone": zone} if zone else {}
    price = re.search(r"(\d+(?:[.,]\d+)?)\s*(?:TND|DT|dinars?|دينار)\b", question, re.I)
    quantity = re.search(r"(\d+(?:[.,]\d+)?)\s*(?:kwh|كيلوواط ساعة)\b", question, re.I)
    page = re.search(r"\bpage\s*(\d+)", question, re.I)
    page = int(page[1]) if page else 1
    if page < 1 or re.search(r"-\d+(?:[.,]\d+)?\s*(?:kwh|tnd|dt)\b", question, re.I):
        raise ValueError()
    if price:
        if not offers or re.search(r"plus de|above|over", question, re.I):
            raise ValueError()
        params["maxPrice"] = price[1].replace(",", ".")
    if quantity:
        if re.search(r"(?:moins de|under|below)\s+\d+(?:[.,]\d+)?\s*kwh", question, re.I):
            raise ValueError()
        params["minQuantityKwh" if offers else "minRemainingKwh"] = quantity[1].replace(",", ".")
    if any(Decimal(v) <= 0 for k, v in params.items() if k != "zone"):
        raise ValueError()
    dates = re.findall(r"\d{4}-\d\d-\d\d(?:[T ]\d\d:\d\d(?::\d\d)?)?", question)
    now = datetime.now(ZoneInfo("Africa/Tunis")).replace(tzinfo=None, microsecond=0)
    if dates or re.search(r"aujourd.hui|today|اليوم|demain|tomorrow|غدا", question, re.I):
        if not offers or len(dates) > 2:
            raise ValueError()
        if dates:
            start = datetime.fromisoformat(dates[0])
            end = datetime.fromisoformat(dates[-1])
            if len(dates[-1]) == 10:
                end += timedelta(days=1)
        else:
            start = now.replace(hour=0, minute=0, second=0)
            if re.search(r"demain|tomorrow|غدا", question, re.I):
                start += timedelta(days=1)
            end = start + timedelta(days=1)
        if end <= max(start, now):
            raise ValueError()
        params.update(startTime=max(start, now).isoformat(), endTime=end.isoformat())
    return params, page


def listing(row, offers):
    zone = row["zone"]
    if not isinstance(zone, str) or not zone.strip():
        raise ValueError("Invalid zone")
    if offers:
        quantity = Decimal(str(row["remainingKwh"]))
        price = Decimal(str(row["pricePerKwh"]))
    else:
        quantity = Decimal(str(row["requestedKwh"])) - Decimal(str(row["reservedKwh"]))
        price = Decimal(str(row["maxPrice"]))
    if not all(v.is_finite() and v > 0 for v in (quantity, price)):
        raise ValueError("Invalid listing")
    return price, " ".join(zone.split()), quantity


def marketplace_answer(question, lang):
    query = listing_query(question)
    if query is None:
        return None
    kind, zone = query
    offers = kind == "offers"
    path = f"/api/{kind}/available"
    base = os.getenv("MARKETPLACE_BASE_URL", "http://127.0.0.1:8083").rstrip("/")
    try:
        params, page = filters(question, offers, zone)
    except ValueError:
        return {"fr": "Précise des filtres valides pour cette recherche.",
                "ar": "حدّد معايير بحث صالحة.",
                "en": "Specify valid filters for this search."}[lang], None
    try:
        token = getattr(g, "access_token", None) if has_request_context() else None
        headers = {"Authorization": "Bearer " + token} if token else {}
        response = httpx.get(base + path, params=params, headers=headers,
                             timeout=httpx.Timeout(5, connect=2), trust_env=False)
        response.raise_for_status()
        rows = response.json(parse_float=Decimal)
        if not isinstance(rows, list):
            raise ValueError("Expected a list")
        items = [listing(row, offers) for row in rows]
    except (httpx.HTTPError, ValueError, KeyError, TypeError, InvalidOperation) as exc:
        raise MarketplaceUnavailable() from exc

    # Never copy household identifiers or the raw HTTP response into chat history.
    if "maxPrice" in params and re.search(r"moins de|under|below", question, re.I):
        items = [row for row in items if row[0] < Decimal(params["maxPrice"])]
    items.sort(reverse=not offers)
    labels = LABELS[lang]
    title = labels[0 if offers else 1]
    price_label = labels[2 if offers else 3]
    location = f" ({zone})" if zone else ""
    lines = [f"{title}{location} : {len(items)}"]
    offset = (page - 1) * 5
    for price, area, quantity in items[offset:offset + 5]:
        lines.append(f"- {area} · {quantity:f} kWh · {price_label} {price:f} TND/kWh")
    if len(items) > 5 or page > 1:
        lines.append(f"Page {page}/{max(1, (len(items) + 4) // 5)}")
    return "\n".join(lines), f"Marketplace GET {path}"
