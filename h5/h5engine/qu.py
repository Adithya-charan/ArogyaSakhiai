"""Lightweight query understanding: ordinals (first..fifth in English, Hindi, Telugu, code-mixed) and dose/visit codes.

"third ANC check-up" must find the table row for check-up number 3, not the sentence that says "second or third
trimester"; "second dose of pentavalent" must find "Penta-2". Both need the number, not the word. Everything here is
plain lookup tables and regular expressions; the Kotlin twin is core/h5-engine QueryUnderstanding.kt.
"""
from __future__ import annotations

import re

from .textnorm import fold

# folded (lower-case, ASCII-ised where the project's fold does so) ordinal words -> number
ORDINALS: dict[str, int] = {
    "first": 1, "1st": 1, "modati": 1, "modatidi": 1, "tholi": 1, "pehla": 1, "pahla": 1, "pehli": 1, "pahli": 1, "pratham": 1, "पहला": 1, "पहली": 1, "पहले": 1, "మొదటి": 1, "మొదటిది": 1,
    "second": 2, "2nd": 2, "rendo": 2, "rendava": 2, "rendu": 2, "dusra": 2, "doosra": 2, "dusri": 2, "doosri": 2, "dusre": 2, "दूसरा": 2, "दूसरी": 2, "दूसरे": 2, "దూసరా": 2, "రెండవ": 2, "రెండో": 2, "రెండవది": 2,
    "third": 3, "3rd": 3, "moodo": 3, "moodava": 3, "mudo": 3, "mudava": 3, "teesra": 3, "tisra": 3, "teesri": 3, "tisri": 3, "teesre": 3, "तीसरा": 3, "तीसरी": 3, "तीसरे": 3, "మూడవ": 3, "మూడో": 3, "మూడవది": 3,
    "fourth": 4, "4th": 4, "nalugo": 4, "nalugava": 4, "naalugo": 4, "nalaugava": 4, "chautha": 4, "chauthi": 4, "chauthe": 4, "chothi": 4, "चौथा": 4, "चौथी": 4, "चौथे": 4, "నాల్గవ": 4, "నాలుగవ": 4, "నాలుగో": 4,
    "fifth": 5, "5th": 5, "aidava": 5, "aido": 5, "ayidava": 5, "paanchva": 5, "panchva": 5, "paanchvi": 5, "पांचवा": 5, "पाँचवा": 5, "ఐదవ": 5, "ఐదో": 5,
}
# an ordinal followed by one of these is not a visit/dose number ("second or third trimester", "first aid")
NOT_NUMBER_AFTER = {"trimester", "trimesters", "aid", "line", "month", "months", "year", "years", "week", "weeks", "birthday", "tihai", "त्रैमासिक", "తైమాసిక"}
JOINERS = {"or", "and", "to", "ya", "aur", "లేదా"}
_WORD = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*|[ऀ-ॿఀ-౿]+")
_CODE = re.compile(r"\b([a-z]{2,6})-(\d)\b")


def ordinal_positions(text: str) -> list[tuple[int, int]]:
    """[(token index, number)] for ordinal words that really mean 'number n' (not 'third trimester')."""
    toks = _WORD.findall(fold(text))
    out = []
    for i, t in enumerate(toks):
        n = ORDINALS.get(t)
        if n is None:
            continue
        nxt = toks[i + 1] if i + 1 < len(toks) else ""
        if nxt in NOT_NUMBER_AFTER:
            continue
        # "second or third trimester": the first ordinal of a pair that ends in "trimester" is a stage, too
        if nxt in JOINERS and i + 3 < len(toks) and toks[i + 2] in ORDINALS and toks[i + 3] in NOT_NUMBER_AFTER:
            continue
        out.append((i, n))
    return out


def ordinal_token(n: int) -> str:
    return f"ord{n}"


def doc_ordinals(text: str) -> list[str]:
    """Document side: ord tokens for ordinal words, and for dose/visit codes such as Penta-2, ANC-3, OPV-3."""
    # Ordinal *words* in running text are not indexed: "second or third trimester", "first dose" etc. are too
    # ambiguous on the document side (measured: indexing them cost dev citations). Only explicit codes count.
    out = []
    out += [ordinal_token(int(m.group(2))) for m in _CODE.finditer(fold(text))]
    return out


# ---- topics: which part of the protocol book a question is about. Section topics come from the document prefix and
# from topic words in the section title, so a visit-list section titled "ANC check-ups" counts as an ANC section.
TOPIC_PATTERNS: dict[str, str] = {
    "anc": r"\banc\b|antenatal|pregnan\w*|garbh\w*|\blmp\b|\bedd\b|pmsma|गर्भ\w*|గర్భ\w*|\bpregnant\b",
    "imm": r"vaccin\w*|\btik[ae]\b|teeka|immunis\w*|\bopv|penta\w*|\brvv|\bpcv|fipv|\bbcg\b|\bmr[- ]?\d|\bje[- ]?\d|\bdpt|hepb|rotavirus|measles|टीका|टीके|టీకా|పెంటా",
    "hbnc": r"hbnc|newborn|navjat|नवजात|hbyc|నవజాత",
    "ncd": r"\bbp\b|hypertension|diabet\w*|\bsugar\b|\bncd\b|madhumeh",
    "nut": r"muac|\bsam\b|\bmam\b|malnutrition|kuposhan|wasting",
    "chd": r"\bors\b|diarrh\w*|\bzinc\b|\bdast\b|dehydrat\w*",
}
PREFIX_TOPIC = {"ANC": "anc", "IMM": "imm", "HBNC": "hbnc", "NCD": "ncd", "NUT": "nut", "CHD": "chd"}
_TOPIC_RE = {k: re.compile(v) for k, v in TOPIC_PATTERNS.items()}


def topics_of(text: str) -> set[str]:
    t = fold(text)
    return {k for k, p in _TOPIC_RE.items() if p.search(t)}


def section_topics(section_id: str, title: str) -> set[str]:
    out = topics_of(title)
    pre = PREFIX_TOPIC.get(section_id.split("-")[0])
    if pre:
        out.add(pre)
    return out
