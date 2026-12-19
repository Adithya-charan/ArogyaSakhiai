"""Deterministic danger-sign engine. Runs before retrieval and before any language model.

    result = DangerEngine().check("2 saal ke bachche ko jhatke aa rahe hain")
    result.escalate        -> True
    result.sections        -> ['ESC-5.1', 'ESC-1.4']
    result.rule_ids        -> ['5.1-fits', '1.4-fits']

No model can switch this decision off: callers only receive the result.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field

from . import textnorm as tn
from .danger_rules import RULES
from .lexicon import NEG_OK, compile_all, compile_population

POP_ORDER = ["P", "D", "N", "I", "C", "A"]


@dataclass
class Hit:
    rule_id: str
    section: str
    population: str


@dataclass
class DangerResult:
    escalate: bool
    hits: list[Hit] = field(default_factory=list)
    populations: set[str] = field(default_factory=set)
    suppressed: str = ""          # reason, when a general (not about a person) question was not escalated
    text: str = ""
    evidence: list[str] = field(default_factory=list)   # concepts that were present when rules fired

    @property
    def sections(self) -> list[str]:
        seen: list[str] = []
        for h in self.hits:
            if h.section not in seen:
                seen.append(h.section)
        return seen

    @property
    def rule_ids(self) -> list[str]:
        return [h.rule_id for h in self.hits]


class Analysis:
    """Concept matches, numbers and the likely patient group for one question."""

    def __init__(self, raw: str, concepts, pops):
        self.text = tn.fold(raw)
        self._concepts, self._pops = concepts, pops
        self._cache: dict[str, bool] = {}
        self.qty = tn.quantities(self.text)
        self.age_days = self._patient_age_days()
        self.populations = self._populations()

    # ------------------------------------------------------------ concept access
    def present(self, name: str) -> bool:
        if name in self._cache:
            return self._cache[name]
        if name == "reassured_unaged":   # age not stated, and the child is playing or feeding well
            self._cache[name] = self.age_days is None and (self.present("drinks_ok") or self.present("playing"))
            return self._cache[name]
        pat = self._concepts.get(name)
        ok = False
        if pat is not None:
            for m in pat.finditer(self.text):
                if m.end() == m.start():
                    continue
                if name in NEG_OK or not tn.negated(self.text, m.start(), m.end()):
                    ok = True
                    break
        self._cache[name] = ok
        return ok

    def spans(self, name: str) -> list[tuple[int, int]]:
        pat = self._concepts[name]
        return [(m.start(), m.end()) for m in pat.finditer(self.text) if m.end() > m.start()]

    def near_qty(self, concept: str, unit_set: set[str], window: int = 45):
        out = []
        for s, e in self.spans(concept):
            for q in self.qty:
                if q.unit in unit_set and (abs(q.start - e) <= window or abs(s - q.end) <= window):
                    out.append(q)
        return out

    # ------------------------------------------------------------ who is the patient
    def _patient_age_days(self) -> float | None:
        age_re = re.compile(r"\s*(?:(?:ka|ki|ke|old|chya)\b|का|की|के|च्या|ల|యసు)")
        cands = []
        for q in self.qty:
            if q.unit in {"day", "week", "month", "year"}:
                tail = self.text[q.end:q.end + 14]
                head = self.text[max(0, q.start - 14):q.start]
                if age_re.match(tail) or re.search(r"(?:age|umar|umra|aayu|उम्र|వయసు)\W{0,4}$", head):
                    cands.append(q)
        for q in self.qty:  # "baby 20 days old", "bachcha 15 din ka"
            if q.unit in {"day", "week", "month", "year"} and re.match(r"\s*(?:old|purana)\b", self.text[q.end:q.end + 8]):
                cands.append(q)
        for q in cands:
            near = self.text[max(0, q.start - 30): q.end + 30]
            if self._pops["baby_word"].search(near):
                return tn.to_days(q)
        for q in cands:  # a bare "5 saal ke" with no baby word is an adult
            if q.unit == "year":
                return tn.to_days(q)
        return None  # "7 mahine ki hai" with no baby word is far more likely a pregnancy than an infant

    def _populations(self) -> set[str]:
        pops: set[str] = set()
        pregnant = bool(self._pops["pregnant"].search(self.text))
        delivered = bool(self._pops["delivered"].search(self.text))
        labour = bool(self._pops["labour"].search(self.text))
        baby = bool(self._pops["baby_word"].search(self.text))
        newborn_word = bool(self._pops["newborn_word"].search(self.text))
        if pregnant or labour:
            pops.add("P")
        if delivered:
            pops.add("D")
            if not (baby and self.age_days is not None and self.age_days > 100):
                pass
        if labour and not pregnant:
            pops.add("P")
        if self.age_days is not None and baby:
            d = self.age_days
            pops.add("N" if d <= 60 else "I" if d < 365 else "C" if d <= 1830 else "S")
            if 60 < d <= 70:
                pops.add("N")          # "2 months old" sits on the border of ESC-4 (up to 2 months) and ESC-5
        elif newborn_word:
            pops.add("N")
        elif baby and not (pregnant and not delivered and False):
            if self.age_days is None:
                if not pregnant or re.search(r"bachch\w*\s+(?:ko|ke|ki|ka)|baby\s+(?:has|is|ko)", self.text):
                    pops.update({"N", "I", "C"})
        elif self.age_days is not None and not (pregnant or delivered):
            d = self.age_days
            pops.add("N" if d <= 60 else "I" if d < 365 else "C" if d <= 1830 else "S")
        # "8 mahina hai" with no baby word and nothing else: most likely a pregnancy
        if not pops:
            for q in self.qty:
                if q.unit == "month" and 1 <= q.value <= 10 and re.match(r"\s*(?:hai|ho|ki hai|ka hai|ho gaya|ho gayi|ho chuka|pura|me\b|mein)", self.text[q.end:q.end + 14]):
                    pops.add("P")
        if not pops:
            pops.add("X")  # adult or unknown: only rules for 'A' apply
        return pops

    # ------------------------------------------------------------ numbers
    def has_person(self) -> bool:
        return self.present("personal_case") or self.age_days is not None

    def has_case_evidence(self) -> bool:
        """A patient group (pregnant, just delivered, baby) or a reported event ("BP 190/110 aaya", "ulti ho rahi hai")
        means the question describes a case, even when no 'meri/uski' style word names the person."""
        return bool(self.populations - {"X"}) or self.present("narrative")

    def is_general_question(self) -> bool:
        if self.present("strong_general") and not self.present("narrative"):
            return True
        if self.present("hypothetical") and not self.has_person():
            return True
        # A timing or quantity question about a case that has been described ("..., kab tak dekhen?", "..., kitna dein?")
        # is not a general question: the danger sign in it still has to be referred.
        return self.present("how_to") and not (self.has_person() or self.has_case_evidence())


# ------------------------------------------------------------------ numeric tests
def _bps(a: Analysis):
    return tn.blood_pressures(a.text)


def _temps(a: Analysis):
    return tn.temperatures_c(a.text)


def _first_range_max(q: tn.Quantity) -> float:
    return q.value2 if q.value2 is not None else q.value


def _n_bp_very_high(a):  return any(s >= 180 or d >= 110 for s, d in _bps(a))
def _n_bp_preg_high(a):  return any(s >= 140 or d >= 90 for s, d in _bps(a))
def _n_temp_over_38(a):  return any(t > 38.0 for t in _temps(a))
def _n_fever_no_low_reading(a):
    t = _temps(a)
    return not t or any(x > 38.0 for x in t)
def _n_temp_newborn_hot(a):  return any(t > 37.2 for t in _temps(a))
def _n_temp_newborn_cold(a): return any(t < 35.5 for t in _temps(a))
def _n_resp(a, lo):
    return any(r >= lo for r in tn.breath_rates(a.text))
def _n_weight(a):
    return any(0.3 <= w < 1.8 for w in tn.weights_kg(a.text)) and (a.present("birth_context") or a.present("baby_word") or "N" in a.populations)


def _n_hb(a):
    for m in re.finditer(r"(?:\bhb\b|haemoglobin|hemoglobin|हीमोग्लोबिन|हिमोग्लोबिन)\D{0,15}(\d+(?:\.\d+)?)", a.text):
        if float(m.group(1)) < 7.0:
            return True
    return False


def _n_pad_heavy(a):
    for m in re.finditer(r"pad\w*\D{0,30}?(\d+)(?:\s*-\s*(\d+))?\s*(?:min|mint|minute|minat)", a.text):
        hi = float(m.group(2) or m.group(1))
        if hi < 5:
            return True
    for m in re.finditer(r"(\d+)\s*(?:min|mint|minute|minat)\w*\D{0,15}pad\w*\s+(?:bhee?g|bhig|big|soak|badal|full|bhar)", a.text):
        if float(m.group(1)) < 5:
            return True
    for m in re.finditer(r"(?:pad|kapda|kapde)\w*\D{0,10}?(\d+)\s*(?:pad|kapd)?\D{0,25}(?:din|day|ghante|hour)", a.text):
        if float(m.group(1)) > 5:
            return True
    for m in re.finditer(r"(\d+)\s*(?:se zyada|se jyada|\+)?\s*pads?\b", a.text):
        if float(m.group(1)) > 5 and re.search(r"din|day|bhar|soak|bhig|changed|badal|badla", a.text):
            return True
    return False


def _n_labour_over_12h(a):
    for m in re.finditer(r"(?:labou?r|prasav|dard).{0,70}?\b(\d+)\s*(?:ghant|hour|hr)|(\d+)\s*(?:ghant|hour|hr)\w*\D{0,25}(?:dard|pain|labou?r|prasav)|pain\D{0,30}?(\d+)\s*(?:ghant|hour|hr)", a.text):
        v = float(m.group(1) or m.group(2) or m.group(3))
        if v > 12:
            return True
    return False


def _n_fever_over_7_days(a):
    for q in a.near_qty("fever", {"day", "week"}, 40):
        days = tn.to_days(q)
        if days > 7.5 and re.match(r"\s*(?:se|tak|ho|hai|from|for|ke|ki|ka|so)\b|\s*$", a.text[q.end:q.end + 10]) or days > 7.5:
            if not re.match(r"\s*(?:pehle|ago|purana|baad)", a.text[q.end:q.end + 10]):
                return True
    return False


def _n_diarrhoea_14d(a):
    for q in a.near_qty("diarrhoea", {"day", "week", "month"}, 45):
        if tn.to_days(q) >= 13.9:
            return True
    return False


def _n_two_dehydration_signs(a):
    signs = sum([a.present("lethargic") or a.present("unconscious"), a.present("sunken_eyes"),
                 a.present("cant_drink") or a.present("drinks_less"), a.present("skin_pinch_slow")])
    return signs >= 2


def _n_infant_under_6m(a):
    return a.age_days is not None and a.age_days < 183


def _n_newborn_jaundice_after_14d(a):
    if not a.present("jaundice") or a.age_days is None:
        return False
    return 15 <= a.age_days <= 60


NUMERIC = {
    "bp_very_high": _n_bp_very_high, "bp_preg_high": _n_bp_preg_high, "temp_over_38": _n_temp_over_38,
    "fever_no_low_reading": _n_fever_no_low_reading, "temp_newborn_hot": _n_temp_newborn_hot,
    "temp_newborn_cold": _n_temp_newborn_cold, "resp_ge_60": lambda a: _n_resp(a, 60),
    "resp_ge_50": lambda a: _n_resp(a, 50), "resp_ge_40": lambda a: _n_resp(a, 40),
    "weight_below_1_8": _n_weight, "hb_below_7": _n_hb, "pad_heavy": _n_pad_heavy,
    "labour_over_12h": _n_labour_over_12h, "fever_over_7_days": _n_fever_over_7_days,
    "diarrhoea_14d": _n_diarrhoea_14d, "two_dehydration_signs": _n_two_dehydration_signs,
    "infant_under_6m": _n_infant_under_6m, "newborn_jaundice_after_14d": _n_newborn_jaundice_after_14d,
}


class DangerEngine:
    def __init__(self, rules: list[dict] | None = None):
        self.rules = rules or RULES
        self._concepts = compile_all()
        self._pops = compile_population()

    def analyse(self, text: str) -> Analysis:
        return Analysis(text, self._concepts, self._pops)

    def check(self, text: str) -> DangerResult:
        a = self.analyse(text)
        hits: list[Hit] = []
        evidence: list[str] = []
        for r in self.rules:
            pops = set(r["pop"]) if r["pop"] != "A" else set("A")
            if "A" not in pops and not (pops & a.populations):
                continue
            if any(not a.present(c) for c in r["all"]):
                continue
            if r["any"] and not any(a.present(c) for c in r["any"]):
                continue
            if any(a.present(c) for c in r["none"]):
                continue
            if r["num"] and not NUMERIC[r["num"]](a):
                continue
            if not (r["all"] or r["any"] or r["num"]):
                continue
            hits.append(Hit(r["id"], r["section"], "".join(sorted(pops & a.populations)) or "A"))
            for c in r["all"] + r["any"]:
                if a.present(c) and c not in evidence:
                    evidence.append(c)
        suppressed = ""
        if hits and a.is_general_question():
            suppressed = "general question that does not describe a person"
            return DangerResult(False, [], a.populations, suppressed, a.text)
        return DangerResult(bool(hits), hits, a.populations, suppressed, a.text, evidence)
