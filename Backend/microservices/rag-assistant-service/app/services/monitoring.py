"""Read only the authenticated household. Never send a token to the model."""
import os
import re
from datetime import datetime, timedelta, date
from decimal import Decimal, InvalidOperation
from urllib.parse import quote
from zoneinfo import ZoneInfo

import httpx
from flask import g, has_request_context


class MonitoringError(Exception):
    def __init__(self, status=503):
        self.status = status
        super().__init__("Monitoring unavailable" if status == 503 else "Household access denied")


PERSONAL = re.compile(r"\b(mon|ma|mes|my|ai-je|j.ai reçu|je peux vendre|puis-je vendre|puis-je en vendre|can i sell|فائضي|استهلاكي|إنتاجي|تنبيهاتي|لدي)\b", re.I)
ALERT = re.compile(r"alert|تنبيه|إنذار", re.I)
ENERGY = re.compile(r"bilan|surplus|excédent|production|consommation|consumption|produce|balance|vendre|sell|فائض|استهلاك|إنتاج", re.I)
LABELS = {
    "fr": ("Production", "Consommation", "Surplus déclaré", "Alertes", "Aucun relevé", "Précise une date AAAA-MM-JJ ou deux dates dans l’ordre."),
    "en": ("Production", "Consumption", "Declared surplus", "Alerts", "No readings", "Give one ISO date or two dates in order."),
    "ar": ("الإنتاج", "الاستهلاك", "الفائض المصرح به", "التنبيهات", "لا توجد قراءات", "حدّد تاريخًا أو تاريخين بالترتيب بصيغة YYYY-MM-DD."),
}


def period(question):
    today = datetime.now(ZoneInfo("Africa/Tunis")).date()
    dates = [date.fromisoformat(d) for d in re.findall(r"\b\d{4}-\d\d-\d\d\b", question)]
    if dates:
        if len(dates) > 2 or dates[0] > dates[-1]:
            raise ValueError()
        return dates[0], dates[-1]
    if re.search(r"hier|yesterday|أمس", question, re.I):
        today -= timedelta(days=1)
    elif re.search(r"semaine|mois|week|month|année|year|أسبوع|شهر|demain|tomorrow|\d", question, re.I):
        raise ValueError()
    return today, today


def monitoring_answer(question, lang):
    alerts = ALERT.search(question)
    if not PERSONAL.search(question) or not (alerts or ENERGY.search(question)):
        return None
    if re.search(r"\b(comment|pourquoi|how(?! many| much)|why|كيف|لماذا)\b", question, re.I):
        return None
    if not has_request_context() or not getattr(g, "access_token", None):
        raise MonitoringError(401)
    household = getattr(g, "household", None)
    if type(household) not in (str, int) or not re.fullmatch(r"[\w-][\w. -]{0,99}", str(household).strip()):
        raise MonitoringError(403)
    household = str(household).strip()
    labels = LABELS[lang]
    path = "alerts" if alerts else "balance"
    source = "Monitoring GET /api/energy/households/{householdId}/" + path
    base = os.getenv("MONITORING_BASE_URL", "http://127.0.0.1:8082").rstrip("/")
    url = f"{base}/api/energy/households/{quote(household, safe='')}/{path}"
    all_alerts = alerts and not re.search(r"aujourd|today|اليوم|hier|yesterday|أمس|\d|mois|semaine|week|month", question, re.I)
    try:
        start, end = period(question)
    except ValueError:
        return labels[5], None
    span = str(start) if start == end else f"{start} – {end}"
    try:
        response = httpx.get(url, params={} if alerts else {"from": str(start), "to": str(end)},
                             headers={"Authorization": "Bearer " + g.access_token},
                             timeout=5, trust_env=False)
        if response.status_code in (401, 403):
            raise MonitoringError(response.status_code)
        if response.status_code == 422 and not alerts:
            return f"{labels[4]} ({span}).", source
        response.raise_for_status()
        data = response.json(parse_float=Decimal)
        rows = data if alerts else [data]
        if not isinstance(rows, list) or any(not isinstance(r, dict) or r["householdId"] != household for r in rows):
            raise ValueError()
        if alerts:
            if not all_alerts:
                rows = [r for r in rows if start <= datetime.fromisoformat(r["createdAt"]).date() <= end]
            if re.search(r"non lues?|unread|غير مقروء", question, re.I):
                rows = [r for r in rows if r["status"] == "UNREAD"]
            suffix = "" if all_alerts else f" ({span})"
            return f"{labels[3]}{suffix} : {len(rows)}", source
        if data["periodStart"] != str(start) or data["periodEnd"] != str(end):
            raise ValueError()
        values = [Decimal(str(data[k])) for k in ("totalProductionKwh", "totalConsumptionKwh", "surplusKwh")]
        if not all(v.is_finite() and v >= 0 for v in values):
            raise ValueError()
        answer = span + "\n" + "\n".join(f"{k} : {v:f} kWh" for k, v in zip(labels, values))
        if re.search("vendre|sell|بيع", question, re.I):
            answer += "\n" + {
                "fr": "La quantité vendable dépend aussi des engagements déjà pris sur la marketplace.",
                "en": "Energy available for sale also depends on existing marketplace commitments.",
                "ar": "تعتمد الكمية المتاحة للبيع أيضًا على الالتزامات السابقة في السوق.",
            }[lang]
        return answer, source
    except (httpx.HTTPError, KeyError, ValueError, TypeError, InvalidOperation) as exc:
        raise MonitoringError() from exc
