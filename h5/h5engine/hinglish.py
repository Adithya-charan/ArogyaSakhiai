"""Hinglish / Hindi / Telugu words mapped to the English vocabulary used in the protocol documents.

Built from the 'Local terms' lines at the top of each protocol plus common worker phrasing.
Used only to expand retrieval queries; it never changes a safety decision.
"""
from __future__ import annotations

import re

from .textnorm import fold

_RAW = {
    # people and states
    "garbh garbhvati pregnant pregnancy gharbh hamil expecting preg": "pregnancy pregnant antenatal",
    "pet se": "pregnant",
    "bachcha bachchi bachche bacche bachchon baby shishu beta beti navjat navjaat": "child baby infant",
    "naya": "newborn", "nayi": "newborn",
    "newborn paida janm": "newborn birth",
    "maa mother": "mother",
    "delivery prasav": "delivery postnatal",
    "operation caesarean csection": "caesarean",
    # symptoms
    "dast patle loose": "diarrhoea",
    "bukhar bukhaar taap tapman": "fever",
    "khansi khasi": "cough",
    "saans sans": "breathing breath",
    "tez": "fast",
    "pasli": "chest indrawing",
    "jhatke jhatka mirgi": "convulsions fits",
    "behosh bhosh": "unconscious",
    "sujan suja suji": "swelling oedema",
    "khoon khun": "bleeding blood",
    "peeliya piliya": "jaundice",
    "ulti ulta": "vomiting vomit",
    "kami": "anaemia",
    "dhundhla": "blurring vision",
    "sir dard sar dard": "headache",
    "kamzor": "weak",
    "sust": "lethargic",
    # care words
    "tika teeka tike tikakaran": "vaccine immunisation vaccination",
    "sui": "injection",
    "boond": "drops",
    "goli": "tablet",
    "dawai dawa": "medicine",
    "jaanch jachcha janch checkup": "check-up",
    "mamta": "mcp card",
    "doodh dudh": "milk breastfeeding",
    "stan": "breast",
    "naal": "umbilical cord",
    "nehlana nahlana nahlaye nehlaye nahlaana": "bathe bathing",
    "garm": "warm",
    "kangaroo": "skin-to-skin",
    "namak": "salt",
    "sugar madhumeh": "diabetes sugar",
    "marij": "patient",
    "exercise vyayam": "physical activity",
    "dubla dubli patla": "wasted malnutrition",
    "kuposhan kuposhit": "malnutrition",
    "baanh": "arm muac",
    "ors jeevan ओआरएस": "ors",
    "khali": "empty stomach",
    "बनाते बनाना बनाएं बनाये": "prepare make mix",
    "ghol": "ors solution",
    "lal": "red",
    "peela peeli": "yellow",
    "hara": "green",
    "kahan dikhayen": "refer",
    "bhejna bhejen": "refer",
    "refer": "refer",
    # time and number words
    "hafte hafta haphte": "weeks",
    "mahine mahina mahino": "months",
    "saal sal": "years",
    "din dino": "days",
    "ghante": "hours",
    "kab": "when schedule due",
    "kitne kitna kitni": "how many dose",
    "kaise": "how",
    "pehla pehli": "first", "doosra dusra doosri": "second", "teesra teesri tisra": "third", "chautha chauthi": "fourth",
    "pichhle pichle": "last previous",
    "baaki": "pending missed due",
    "chhut chhoot": "missed",
    "overdue": "overdue",
    "grace": "grace",
    "ghar": "home",
    "anganwadi": "anganwadi",
    "ward": "village",
    "register": "register",
    "list": "list",
    "visit": "visit home visit",
    "dikh": "listed",
    "mana maana maane": "considered counted",
    "refill": "refill",
    "dukh dard": "pain",
    "pad": "pad",
    "paani pani": "water fluid",
    "thaili": "membranes water bag",
    "aam": "routine",
    "pooch puch poochna puchna poochni puchni poocho": "ask",
    "chautha chauthi chauth": "fourth 4th", "pehla pehli pahla": "first 1st", "doosra dusra doosri": "second 2nd",
    "teesra teesri tisra": "third 3rd",
    "exercise vyayam": "physical activity",
    "tape": "tape muac",
    "kaam": "work",
    "aankh aankhen": "eyes", "haath hath": "hands", "chehra chehre muh": "face",
    "khana khilana": "feeding food", "pilana pilaye pilayen pilate": "give feeding",
    "dena deni dene de": "give",
    "lagta lagte lagti lagana lagwana": "given vaccine",
    "kitni baar": "how often times",
    "rakhna rakhte": "keep",
    "bahar": "outside",
    "wapas": "return back",
    "phir": "again",
    "tak": "until till",
    "upar": "above",
    "niche neeche": "below",
    "zyada jyada": "more",
    "kam": "less",
    "umar": "age",
    "jaaye jaana jana": "go",
    "manana": "consider",
    "pehchane pehchanna pehchan": "identify signs",
    "lakshan": "signs symptoms",
    "kya karen kya karein kya karu kya kare": "what to do",
}

_MAP: dict[str, list[str]] = {}
for keys, val in _RAW.items():
    for k in keys.split():
        _MAP.setdefault(fold(k), []).extend(val.split())

_DEV = {  # Devanagari / Telugu single words
    "दस्त": "diarrhoea", "बुखार": "fever", "खांसी": "cough", "टीका": "vaccine immunisation", "टीके": "vaccine immunisation",
    "गर्भवती": "pregnant pregnancy", "गर्भ": "pregnancy", "बच्चा": "child baby", "बच्चे": "child baby", "नवजात": "newborn",
    "सूजन": "swelling", "खून": "bleeding blood", "झटके": "convulsions fits", "बेहोश": "unconscious", "सांस": "breathing",
    "दवा": "medicine", "गोली": "tablet", "हफ्ते": "weeks", "महीने": "months", "दिन": "days", "साल": "years",
    "జ్వరం": "fever", "విరేచనాలు": "diarrhoea", "గర్భిణి": "pregnant", "గర్భం": "pregnancy", "టీకా": "vaccine", "శిశువు": "newborn",
}
_DEV.update({  # Hindi, Telugu and Romanised-Telugu words for schedule questions
    "एएनसी": "anc antenatal", "जांच": "check-up", "जाँच": "check-up", "हफ्तों": "weeks", "हफ्ता": "weeks", "बीसीजी": "bcg", "विटामिन": "vitamin",
    "खुराक": "dose", "डोज़": "dose", "डोज": "dose", "डीपीटी": "dpt", "बूस्टर": "booster", "उम्र": "age", "प्रसव": "delivery", "अस्पताल": "hospital facility",
    "विज़िट": "visit", "विजिट": "visit", "लिस्ट": "list", "ओवरड्यू": "overdue", "मतलब": "meaning", "सुरक्षित": "pmsma", "मातृत्व": "pmsma",
    "अभियान": "pmsma", "पेंटा": "penta pentavalent", "पोलियो": "opv polio", "कितनी": "how many", "कितने": "how many", "कब": "when",
    "ఎన్ని": "how many", "చెకప్": "check-up", "చెకప్‌లు": "check-up", "సందర్శన": "visit", "సందర్శనలు": "visit", "విటమిన్": "vitamin", "డోస్": "dose",
    "కాన్పు": "delivery", "ఆసుపత్రి": "hospital facility", "నవజాత": "newborn", "ఇంటి": "home", "రోజుల్లో": "days", "తేదీ": "date", "తేదీన": "date",
    "ప్రతి": "every", "నెల": "month", "వారాలకు": "weeks", "వారాల": "weeks", "కనీసం": "minimum", "ఎప్పుడు": "when", "ఎప్పుడు": "when",
    "టీకాలు": "vaccine immunisation", "గర్భిణీ": "pregnant", "గర్భిణీకి": "pregnant", "అవసరం": "need", "నమోదు": "register registration",
})
_MAP.update({fold(k): v.split() for k, v in _DEV.items()})
_TE_ROMAN = {  # Romanised Telugu: query side only, never added to the documents
    "kanisam": "minimum", "enni": "how many", "eppudu": "when", "veyali veyyali": "give", "teekalu teeka": "vaccine immunisation",
    "vaaralaku vaaram vaarala": "weeks", "madhya": "between gap", "entha": "how much", "garbhini": "pregnant pregnancy",
    "kavali": "need", "undali": "should", "rendu": "two", "chesukovali": "do",
}
for _k, _v in _TE_ROMAN.items():
    for _w in _k.split():
        _MAP.setdefault(fold(_w), []).extend(_v.split())

_TOKEN = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*|[ऀ-ॿఀ-౿]+")


def doc_aliases(text: str) -> list[str]:
    """Hinglish words that mean the same as English words found in a protocol section (document-side expansion)."""
    words = set(re.findall(r"[a-z0-9]+", fold(text)))
    out: list[str] = []
    for key, vals in _REVERSE:
        if all(v in words for v in vals):
            out.append(key)
    return out


def tokenize(text: str) -> list[str]:
    """Folded tokens, with hyphenated codes also split ('penta-2' -> penta-2, penta, 2)."""
    out: list[str] = []
    for t in _TOKEN.findall(fold(text)):
        out.append(t)
        if "-" in t:
            out.extend(t.split("-"))
    return out


def expand(text: str) -> list[str]:
    """Original tokens plus English protocol words for known Hinglish words."""
    toks = tokenize(text)
    out = list(toks)
    for t in toks:
        out.extend(_MAP.get(t, ()))
    return out


_REVERSE: list[tuple[str, tuple[str, ...]]] = []
for _k, _v in _RAW.items():
    _vals = tuple(w for w in fold(_v).split())
    if len(_vals) <= 2 and _vals:
        for _key in _k.split():
            if _key.isascii() and len(_key) > 3:
                _REVERSE.append((fold(_key), _vals))
