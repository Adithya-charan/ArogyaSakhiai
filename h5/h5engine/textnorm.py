"""Text normalisation and number extraction for code-mixed worker questions.

Everything here is deterministic. No model is involved.
Patterns elsewhere are written against the *folded* form of the text (see `fold`), so
`khoon` / `khun`, `bukhaar` / `bukhar`, `jhatke` / `jhatkey` all meet in one spelling.
"""
from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass

_ZW = dict.fromkeys(map(ord, "​‌‍⁠﻿"), None)
_DEV_FIX = str.maketrans({"़": None, "ँ": "ं"})  # nukta removed, chandrabindu -> anusvara
_DIGITS = {ord(c): str(i) for i, c in enumerate("०१२३४५६७८९")}
_DIGITS.update({ord(c): str(i) for i, c in enumerate("౦౧౨౩౪౫౬౭౮౯")})
_DIGITS.update({ord(c): str(i) for i, c in enumerate("০১২৩৪৫৬৭৮৯")})
_DIGITS.update({ord(c): str(i) for i, c in enumerate("०१२३४५६७८९")})
_FOLDS = (("aa", "a"), ("ee", "i"), ("oo", "u"), ("ii", "i"), ("uu", "u"))
_WORDNUM = {"one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8,
            "nine": 9, "ten": 10, "ek": 1, "do": 2, "teen": 3, "char": 4, "paanch": 5, "panch": 5,
            "chhe": 6, "che": 6, "saat": 7, "sat": 7, "aath": 8, "nau": 9, "das": 10}


def fold(text: str) -> str:
    """Lower-case, strip invisible characters, fold doubled vowels, keep other scripts as they are."""
    t = unicodedata.normalize("NFKC", text or "").translate(_ZW).translate(_DEV_FIX).translate(_DIGITS).lower()
    t = t.replace("’", "'").replace("‘", "'").replace("–", "-").replace("—", "-").replace("−", "-")
    t = t.replace("°", " degree ").replace("℃", " c ").replace("℉", " f ")
    for a, b in _FOLDS:
        t = t.replace(a, b)
    t = re.sub(r"(\d)\s*(?:varshachya|varshanchya|varshacha|varshachi|varshancha)\b", r"\1 saal ka", t)
    t = re.sub(r"(\d)\s*(?:mahinyachya|mahinyanchya|mahinyacha|mahinyachi)\b", r"\1 mahine ka", t)
    t = re.sub(r"(\d)\s*(?:divsachya|divsanchya|divsacha)\b", r"\1 din ka", t)
    t = re.sub(r"(\d)\s*(?:సంవత్సరాల|ఏళ్ల|ఏళ్ళ)", r"\1 saal ka", t)
    t = re.sub(r"(\d)\s*(?:నెలల)", r"\1 mahine ka", t)
    t = re.sub(r"(\d)\s*(?:రోజుల)", r"\1 din ka", t)
    return re.sub(r"\s+", " ", t).strip()


def fold_pattern(src: str) -> str:
    """Apply the same vowel folding to a regex source written by a person."""
    out = src
    for a, b in _FOLDS:
        out = out.replace(a, b)
    return out


# ------------------------------------------------------------------ negation
NEG_WORDS = {"nahi", "nahin", "nhi", "nahi.", "nai", "no", "not", "never", "without", "bina", "nahee",
             "नहीं", "नही", "नहि", "లేదు", "లేవు", "కాదు", "illa", "illai", "naahi", "nako", "nahiye",
             "n't", "isnt", "isn't", "dont", "don't", "doesnt", "doesn't", "didnt", "didn't", "nil", "zero"}
CLAUSE_BREAK = re.compile(r"[,;.?!]|\b(?:par|lekin|magar|but|however|aur|jabki|though|although|baki|baaki|baki)\b|पर |लेकिन|मगर")
_TOKEN = re.compile(r"[^\W_]+(?:'[a-z]+)?|[ऀ-ॿఀ-౿ঀ-৿]+", re.UNICODE)


def tokens(text: str) -> list[str]:
    return _TOKEN.findall(text)


def negated(text: str, start: int, end: int, before: int = 2, after: int = 3) -> bool:
    """True when a negation word sits next to the match, inside the same clause."""
    cstart = 0
    for m in CLAUSE_BREAK.finditer(text, 0, start):
        cstart = m.end()
    m = CLAUSE_BREAK.search(text, end)
    cend = m.start() if m else len(text)
    left = tokens(text[cstart:start])[-before:]
    right = tokens(text[end:cend])[:after]
    return any(w in NEG_WORDS or w.endswith("n't") for w in left + right)


# ------------------------------------------------------------------ numbers
@dataclass(frozen=True)
class Quantity:
    value: float
    unit: str       # normalised unit: day, week, month, year, hour, minute, kg, g, ...
    start: int
    end: int
    value2: float | None = None  # upper end of a range such as "3-4 minute"


_UNIT_ALIASES = {
    "din": "day", "days": "day", "day": "day", "dino": "day", "divas": "day", "दिन": "day", "రోజు": "day", "రోజుల": "day",
    "hafte": "week", "hafta": "week", "haphte": "week", "week": "week", "weeks": "week", "wk": "week", "wks": "week",
    "हफ्ते": "week", "हफ़्ते": "week", "सप्ताह": "week", "వారాల": "week", "వారం": "week", "aathvade": "week",
    "mahine": "month", "mahina": "month", "mahino": "month", "mahinay": "month", "month": "month", "months": "month",
    "mo": "month", "महीने": "month", "महीना": "month", "माह": "month", "నెల": "month", "నెలల": "month", "mahinyache": "month",
    "saal": "year", "sal": "year", "sala": "year", "years": "year", "year": "year", "yr": "year", "yrs": "year",
    "varsh": "year", "varshachya": "year", "varsha": "year", "वर्ष": "year", "साल": "year", "సంవత్సర": "year", "ఏళ్ల": "year",
    "ghante": "hour", "ghanta": "hour", "ghantey": "hour", "hour": "hour", "hours": "hour", "hr": "hour", "hrs": "hour",
    "घंटे": "hour", "घण्टे": "hour", "గంటల": "hour",
    "minute": "minute", "minutes": "minute", "min": "minute", "mins": "minute", "mint": "minute", "minat": "minute",
    "मिनट": "minute", "నిమిషాల": "minute",
    "kg": "kg", "kilo": "kg", "kgs": "kg", "किलो": "kg", "కిలో": "kg",
    "gram": "g", "grams": "g", "gm": "g", "g": "g", "ग्राम": "g",
}
_NUM = r"(\d+(?:\.\d+)?)"
_QTY = re.compile(_NUM + r"(?:\s*(?:-|to|se|ya|or)\s*" + _NUM + r")?\s*([a-zऀ-ॿఀ-౿]+)")
_WORDQTY = re.compile(r"\b(" + "|".join(_WORDNUM) + r")\s+([a-z]+)\b")


def _unit(word: str) -> str | None:
    u = _UNIT_ALIASES.get(word)
    if u or word.isascii():
        return u
    for k in sorted(_UNIT_ALIASES, key=len, reverse=True):  # Devanagari / Telugu words carry endings
        if not k.isascii() and word.startswith(k):
            return _UNIT_ALIASES[k]
    return None


def quantities(text: str) -> list[Quantity]:
    """Numbers followed by a unit: '3-4 minute', '2 saal', '1.6 kg', '14 din'."""
    out: list[Quantity] = []
    for m in _QTY.finditer(text):
        unit = _unit(m.group(3))
        if unit:
            out.append(Quantity(float(m.group(1)), unit, m.start(), m.end(),
                                float(m.group(2)) if m.group(2) else None))
    for m in _WORDQTY.finditer(text):
        unit = _UNIT_ALIASES.get(m.group(2))
        if unit:
            out.append(Quantity(float(_WORDNUM[m.group(1)]), unit, m.start(), m.end()))
    return sorted(out, key=lambda q: q.start)


def to_days(q: Quantity) -> float:
    f = {"day": 1, "week": 7, "month": 30.4, "year": 365.25}.get(q.unit)
    return q.value * f if f else float("nan")


_BP = re.compile(r"(?<![\d./])(\d{2,3})\s*(?:/|\\|by|bye|upon|over|ke upar|per|x)\s*(\d{2,3})(?![\d/])")


def blood_pressures(text: str) -> list[tuple[int, int]]:
    out = []
    for m in _BP.finditer(text):
        s, d = int(m.group(1)), int(m.group(2))
        if 60 <= s <= 300 and 30 <= d <= 200 and s > d:
            out.append((s, d))
    return out


_TEMP = re.compile(r"(?<![\d./])(\d{2,3}(?:\.\d)?)\s*(degree|deg|f\b|c\b|fahrenheit|celsius|farenheit|digri)?")


def temperatures_c(text: str) -> list[float]:
    """Body temperatures found next to a fever/temperature word or an explicit unit, in Celsius."""
    out = []
    for m in _TEMP.finditer(text):
        try:
            v = float(m.group(1))
        except ValueError:
            continue
        unit = m.group(2) or ""
        near = text[max(0, m.start() - 40): m.end() + 25]
        has_ctx = bool(re.search(r"temp|bukhar|fever|thermometer|taap|degree|tapman|बुखार|ज्वर|జ్వర", near)) or bool(unit)
        if not has_ctx:
            continue
        if 34.0 <= v <= 43.0:
            out.append(v)
        elif 93.0 <= v <= 109.0:
            out.append(round((v - 32) * 5 / 9, 2))
    return out


def breath_rates(text: str) -> list[int]:
    out = []
    for m in re.finditer(r"(\d{2,3})\s*(?:breaths?|saans|sans|per\s*min|/\s*min|bar|baar|times)", text):
        out.append(int(m.group(1)))
    for m in re.finditer(r"(?:saans|sans|breath\w*|respirat\w*|\brr\b|rate)\D{0,25}?(\d{2,3})(?!\s*(?:din|day|week|hafte|mahin|saal|year|kg|/))", text):
        out.append(int(m.group(1)))
    return [r for r in out if 10 <= r <= 150]


def weights_kg(text: str) -> list[float]:
    out = []
    for q in quantities(text):
        if q.unit == "kg":
            out.append(q.value)
        elif q.unit == "g" and q.value >= 400:
            out.append(q.value / 1000)
    return out
