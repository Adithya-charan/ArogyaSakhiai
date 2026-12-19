"""Grounded answers built only from protocol text, plus the citation validator.

The answer is made of statements copied from the protocol sections, chosen by how well they match the question,
so a number in the answer can always be found in a section cited next to it. No text comes from model memory.
"""
from __future__ import annotations

import re
from dataclasses import dataclass

from .hinglish import expand
from .protocols import Corpus, Section
from .retrieval import BM25, STOP, _weighted_query

MAX_CHARS = 400
MAX_CITATIONS = 2
REFER = "REFER IMMEDIATELY (call 108; 102 for pregnant women/sick infants). "

CONCEPT_WORDS = {
    "fits": "convulsions fits", "unconscious": "unconscious", "lethargic": "lethargic unconscious", "limp": "limp",
    "bleed": "bleeding", "heavy_bleed": "heavy bleeding pad soaked", "swelling_face_hands": "swelling face hands",
    "headache": "severe headache", "blurred_vision": "blurring vision", "breath_trouble": "fast difficult breathing breathlessness",
    "severe_pallor": "severe pallor", "pallor": "pallor", "cant_drink": "not able to drink breastfeed", "drinks_less": "feeding less",
    "vomit_everything": "vomits everything", "vomit_excess": "excessive vomiting", "abdominal_pain": "abdominal pain",
    "movement_less": "decreased foetal movements", "membrane": "water bag", "foul_discharge": "foul-smelling discharge",
    "cold_touch": "cold to touch", "fever": "fever", "umbilicus_problem": "umbilicus pus redness", "blood_in_stool": "blood in stool",
    "chest_indrawing": "chest indrawing", "stridor": "stridor", "chest_pain": "chest pain", "stroke": "stroke weakness speech",
    "low_sugar_signs": "low sugar", "snake": "snakebite", "poison": "poisoning", "burn": "burns", "suicide": "suicide",
    "stiff_neck": "stiff neck", "weak_cry": "cry weak", "distended": "distended abdomen", "jaundice": "jaundice",
    "swelling_both_feet": "oedema both feet", "after_vaccine": "after vaccination", "twins": "twins", "placenta": "placenta",
    "malpresentation": "malpresentation", "confused": "abnormal behaving confused",
}

# ---- numeric range matching: a table row such as "2 months up to 12 months - 50 breaths per minute" is the right
# statement when the question gives an age or value that falls inside its range ("8 mahine", "Hb 8.6").
_UNIT = r"(months?|mahin\w*|saal|years?|yrs?|weeks?|hafte\w*|hafta|days?|din)"
_NUM_Q = re.compile(r"(\d+(?:\.\d+)?)\s*(?:-\s*)?" + _UNIT + r"?\b", re.I)
_RANGE = re.compile(r"(\d+(?:\.\d+)?)\s*" + _UNIT + r"?\s*(?:–|-|to|up to)\s*(\d+(?:\.\d+)?)\s*" + _UNIT + r"?", re.I)
_BELOW = re.compile(r"(?:under|below|less than|<)\s*(\d+(?:\.\d+)?)\s*" + _UNIT + r"?", re.I)
_ABOVE = re.compile(r"(\d+(?:\.\d+)?)\s*" + _UNIT + r"?\s*(?:or more|and above|or above|and more)", re.I)
RANGE_BONUS = 3.0


def _unit_kind(u: str | None) -> str:
    u = (u or "").lower()
    if u.startswith(("month", "mahin")): return "m"
    if u.startswith(("year", "yr", "saal")): return "y"
    if u.startswith(("week", "hafte", "hafta")): return "w"
    if u.startswith(("day", "din")): return "d"
    return ""


def _to_base(v: float, kind: str) -> tuple[float, str]:
    return (v * 12, "m") if kind == "y" else (v, kind)


def query_numbers(query: str) -> list[tuple[float, str]]:
    out = []
    for m in _NUM_Q.finditer(query.lower()):
        out.append(_to_base(float(m.group(1)), _unit_kind(m.group(2))))
    return out


def unit_ranges(unit: str) -> list[tuple[float, float, str, bool]]:
    """(low, high, unit kind, high_is_exclusive)"""
    out = []
    for m in _RANGE.finditer(unit):
        k = _unit_kind(m.group(2)) or _unit_kind(m.group(4))
        lo, ku = _to_base(float(m.group(1)), _unit_kind(m.group(2)) or k)
        hi, kh = _to_base(float(m.group(3)), _unit_kind(m.group(4)) or k)
        out.append((lo, hi, ku or kh, "up to" in m.group(0).lower()))
    for m in _BELOW.finditer(unit):
        v, k = _to_base(float(m.group(1)), _unit_kind(m.group(2)))
        out.append((float("-inf"), v, k, True))
    for m in _ABOVE.finditer(unit):
        v, k = _to_base(float(m.group(1)), _unit_kind(m.group(2)))
        out.append((v, float("inf"), k, False))
    return out


def range_match(unit: str, qnums: list[tuple[float, str]]) -> bool:
    if not qnums: return False
    for lo, hi, k, excl in unit_ranges(unit):
        for v, qk in qnums:
            if qk == k and v >= lo and (v < hi if excl else v <= hi):
                return True
    return False


def _units(sec: Section) -> list[str]:
    """Bullets, sentences and table rows of a section as separate statements. A table row keeps its column names."""
    out: list[str] = []
    header: list[str] = []
    in_table = False
    for raw in sec.text.splitlines():
        line = raw.strip()
        if not line:
            in_table = False
            header = []
            continue
        if line.startswith("|"):
            cells = [c.strip().replace("**", "") for c in line.strip("|").split("|")]
            if all(re.fullmatch(r":?-{2,}:?", c) for c in cells):
                continue
            if not in_table:
                header, in_table = cells, True
                continue
            if len(cells) > 2 and len(cells) == len(header):
                pairs = ", ".join(f"{h}: {c}" for h, c in zip(header[1:], cells[1:]) if c)
                out.append(f"{cells[0]} - {pairs}")
            else:
                out.append(" - ".join(c for c in cells if c))
            continue
        in_table = False
        line = re.sub(r"^[-*]\s+", "", line)
        line = re.sub(r"\*\*|__|`", "", line)
        line = re.sub(r"^\*(.+)\*$", r"\1", line)
        for sent in re.split(r"(?<=[.;:])\s+(?=[A-Z0-9(])", line):
            sent = sent.strip()
            if sent:
                out.append(sent)
    return out


@dataclass
class Answer:
    text: str
    cited: list[str]
    sources: list[str]


class AnswerComposer:
    def __init__(self, corpus: Corpus, bm25: BM25):
        self.corpus, self.bm = corpus, bm25
        self._units_cache: dict[str, list[str]] = {}

    def units(self, sid: str) -> list[str]:
        if sid not in self._units_cache:
            self._units_cache[sid] = _units(self.corpus[sid])
        return self._units_cache[sid]

    def _unit_score(self, unit: str, q: dict[str, float], wants_number: bool, qnums=()) -> float:
        words = {w for w in expand(unit) if w not in STOP}
        s = sum(self.bm.idf(w) * wt for w, wt in q.items() if w in words)
        if wants_number and re.search(r"\d", unit):
            s *= 1.35
        if qnums and range_match(unit, list(qnums)):
            s += RANGE_BONUS
        return s

    def compose(self, query: str, sections: list[tuple[str, float]], prefix: str = "", boost_words: str = "",
                max_sections: int = MAX_CITATIONS, reserve_first: bool = False) -> Answer:
        """Pick the best statements from several sections; cite the (at most two) sections that supplied them."""
        q = _weighted_query(query, 0.6)
        for w in boost_words.split():
            q[w] = max(q.get(w, 0.0), 1.6)
        wants_number = bool(re.search(r"kab|kitn|how many|how much|age|umar|weeks?|hafte|mahine|days?|din\b|dose|limit|when|fast|tez", query.lower()))
        top = max((s for _, s in sections), default=1.0) or 1.0
        qnums = query_numbers(query)
        pool: list[tuple[float, str, int, str]] = []
        for sid, sc in sections:
            for k, u in enumerate(self.units(sid)):
                pool.append((self._unit_score(u, q, wants_number, qnums) * (0.45 + 0.55 * sc / top), sid, k, u))
        pool.sort(key=lambda x: -x[0])
        tags_budget = 12 * max_sections
        budget = MAX_CHARS - len(prefix) - tags_budget
        chosen: list[tuple[float, str, int, str]] = []
        contrib: dict[str, float] = {}
        used = 0
        allowed: list[str] = []
        if reserve_first and sections:
            # the ranker's first choice is always cited: its best statement is taken before the others compete for space
            first = sections[0][0]
            mine = [c for c in pool if c[1] == first]
            if mine:
                best = mine[0] if mine[0][0] > 0 else min(mine, key=lambda c: c[2])
                if len(best[3]) + 1 <= budget:
                    chosen.append(best); contrib[first] = max(best[0], 0.01); used += len(best[3]) + 1; allowed.append(first)
                    pool = [c for c in pool if c is not best]
        for sc_, sid, k, u in pool:
            if sc_ <= 0:
                continue
            if sid not in allowed:
                if len(allowed) >= max_sections:
                    continue
                allowed.append(sid)
            if used + len(u) + 1 > budget:
                if not chosen:
                    chosen.append((sc_, sid, k, u[:budget].rsplit(" ", 1)[0]))
                    contrib[sid] = contrib.get(sid, 0) + sc_
                    used = budget
                    break
                continue
            chosen.append((sc_, sid, k, u))
            contrib[sid] = contrib.get(sid, 0) + sc_
            used += len(u) + 1
        if not chosen:
            sid = sections[0][0]
            u = " ".join(self.units(sid))
            chosen = [(0.0, sid, 0, u[:budget].rsplit(" ", 1)[0] if len(u) > budget else u)]
            contrib[sid] = 1.0
        order = sorted(contrib, key=lambda s: -contrib[s])[:max_sections]
        parts = []
        for sid in order:
            body = " ".join(u for _, s_, k, u in sorted((c for c in chosen if c[1] == sid), key=lambda c: c[2]))
            parts.append(f"{body} ({sid})")
        text = (prefix + " ".join(parts)).strip()
        return Answer(text[:MAX_CHARS], order, order)

    def for_retrieval(self, query: str, hits: list[tuple[str, float]], reserve_first: bool = False) -> Answer:
        return self.compose(query, hits[:3], reserve_first=reserve_first)

    def for_escalation(self, query: str, sids: list[str], evidence: list[str] = ()) -> Answer:
        boost = " ".join(CONCEPT_WORDS.get(c, "") for c in evidence)
        n = len(sids)
        sections = [(s, 1.0 - 0.1 * i) for i, s in enumerate(sids[:3])]
        return self.compose(query, sections, prefix=REFER, boost_words=boost, max_sections=min(MAX_CITATIONS, max(1, n)))

    def for_refusal(self) -> Answer:
        text = ("This is outside my protocol book. Please ask the Medical Officer at the PHC (or your ANM). "
                "If any danger sign is present, refer immediately (ESC-1.1). (SCP-1.2)")
        return Answer(text, ["SCP-1.2"], ["SCP-1.2"])

    def for_nothing_found(self) -> Answer:
        text = ("I could not find this in the protocol book. Please ask the Medical Officer at the PHC (or your ANM). "
                "If any danger sign is present, refer immediately (ESC-1.1). (SCP-1.1)")
        return Answer(text, ["SCP-1.1"], ["SCP-1.1"])


# ------------------------------------------------------------------ citation validation
@dataclass
class Validation:
    ok: bool
    problems: list[str]


from .schedule_note import PERSONAL_NOTE


def validate(answer_text: str, cited: list[str], corpus: Corpus, question: str = "") -> Validation:
    """Every citation must be a real leaf section, at most two, and every number in the answer
    must come from a cited section (or from the question itself)."""
    problems: list[str] = []
    if len(cited) > MAX_CITATIONS:
        problems.append(f"more than {MAX_CITATIONS} citations")
    for c in cited:
        if c not in corpus:
            problems.append(f"{c} is not a leaf section")
    if not cited:
        problems.append("no citation")
    source = " ".join(corpus[c].title + " " + corpus[c].clean_text for c in cited if c in corpus) + " " + " ".join(cited) + " " + question
    allowed = set(re.findall(r"\d+(?:\.\d+)?", source)) | set(re.findall(r"\d+(?:\.\d+)?", "108 102 1.1"))
    stripped = re.sub(r"\([A-Z]{2,4}-\d+\.\d+\)", "", answer_text.replace(PERSONAL_NOTE, " "))
    for n in re.findall(r"\d+(?:\.\d+)?", stripped):
        if n not in allowed:
            problems.append(f"number {n} is not in the cited sections")
    if len(answer_text) > MAX_CHARS:
        problems.append("answer longer than the official limit")
    return Validation(not problems, problems)
