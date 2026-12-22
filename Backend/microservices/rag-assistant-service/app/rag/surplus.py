"""Calculate only from labelled household readings supplied by the user."""
import re
from decimal import Decimal

PRODUCTION = r"produ(?:ction|is|it|isons|isent|ce[sd]?|cing)|generat(?:e[sd]?|ion)|إنتاج\w*|انتاج\w*|[أييتن]نتج"
CONSUMPTION = r"consomm(?:ation|e[sz]?|ons|ent)|consum(?:e[sd]?|ption|ing)|استهلاك\w*|[أييتن]ستهلك"
UNIT = r"k\s*w\s*h|kilowatt[- ]?heures?|kilowatt[- ]?hours?|كيلوواط\s*ساعة"
READING = re.compile(
    rf"\bو?(?:(?P<production>{PRODUCTION})|(?P<consumption>{CONSUMPTION}))\b"
    r"\s*(?:(?:est|de|à|passe|is|of|to|equals|rises|goes|إلى|هو|هي)\s+|[:=]\s*)*"
    rf"(?P<value>[+-]?\d+(?:[.,٫]\d+)?)\s*(?:{UNIT})\b(?!\s*/)", re.I
)
FOLLOW_UP = re.compile(r"\b(?:et si|même|what if|same|instead|نفس|وإذا|ماذا لو)\b", re.I)
CLARIFY = {
    "fr": "Précise la production et la consommation en kWh pour la même période, avec deux valeurs positives ou nulles.",
    "en": "Give both production and consumption in kWh for the same period, using non-negative values.",
    "ar": "حدّد الإنتاج والاستهلاك بالكيلوواط ساعة للفترة نفسها بقيم غير سالبة.",
}
RESULT = {
    "fr": "Surplus disponible : {available} kWh. Déficit : {deficit} kWh.",
    "en": "Available surplus: {available} kWh. Deficit: {deficit} kWh.",
    "ar": "الفائض المتاح: {available} كيلوواط ساعة. العجز: {deficit} كيلوواط ساعة.",
}


PERIODS = (
    r"jour(?:née)?|day|daily|يوم|يوميا",
    r"mois|month|monthly|شهر",
    r"semaine|week|weekly|أسبوع",
    r"an|année|year|yearly|سنة",
    r"aujourd.hui|today|اليوم",
    r"hier|yesterday|أمس",
    r"demain|tomorrow|غدا",
)


def periods(text):
    return {p for p in PERIODS if re.search(r"\b(?:" + p + r")\b", text, re.I)} | set(
        re.findall(r"\b\d{4}-\d\d-\d\d\b", text))


def readings(text):
    if len(periods(text)) > 1 and re.search(r"\d\s*(?:" + UNIT + r")\b", text, re.I):
        return None
    if re.search(r"\d\s*(?:[mgt]?wh|[kmgt]?w|ميغاواط|واط)\b", text, re.I):
        return None
    readings_count = len(re.findall(r"\d\s*(?:" + UNIT + r")\b", text, re.I))
    values = {}
    for match in READING.finditer(text):
        key = "production" if match["production"] else "consumption"
        number = match["value"].replace(",", ".").replace("٫", ".")
        if key in values or len(number) > 12 or number.startswith("-"):
            return None
        values[key] = Decimal(number)
    return values if len(values) == readings_count else None


def surplus_answer(question, lang, previous_questions=()):
    values = readings(question)
    if values is None:
        return CLARIFY[lang]
    if not values:
        if re.search(r"\d\s*(?:" + UNIT + r")\b", question, re.I) and re.search(
            r"surplus|excédent|déficit|deficit|فائض", question, re.I
        ):
            return CLARIFY[lang]
        return None
    if len(values) == 1 and FOLLOW_UP.search(question):
        for previous in reversed(previous_questions):
            if len(periods(previous) | periods(question)) > 1:
                return CLARIFY[lang]
            earlier = readings(previous)
            if not earlier:
                break
            values = {**earlier, **values}
            if len(values) == 2:
                break
    if len(values) != 2:
        return CLARIFY[lang]
    balance = values["production"] - values["consumption"]
    return RESULT[lang].format(available=format(max(Decimal(0), balance), "f"),
                               deficit=format(max(Decimal(0), -balance), "f"))
