"""Structured schedule understanding: a catalogue extracted from the protocol text and a lookup in front of BM25.

Build  (build_catalogue):  protocol sections -> schedule records (visit/dose number, age or gestation window, item code,
                           source section, exact source statement). Nothing is typed in by hand; every value is parsed from
                           the section text, and rows that cannot be parsed are flagged instead of guessed.
Query  (parse_query):      question -> intervention, visit/dose number, intent (schedule | gap | visit_list | meaning), personal?
Lookup (lookup):           intent -> the record(s) that define the schedule, with the section to cite.
It only answers when the question names an intervention AND the catalogue holds a matching record; otherwise it returns
None and the normal BM25 + n-gram retrieval runs. It runs after the danger and scope checks, so it can never answer an
emergency or restricted question.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field

from .qu import NOT_NUMBER_AFTER, ORDINALS, _WORD, ordinal_positions
from .textnorm import fold
import unicodedata


def _low(x: str) -> str:
    """plain lower-case text: the patterns below are written in ordinary spellings, not in fold()'s phonetic spellings"""
    return unicodedata.normalize("NFC", x).lower()

# ------------------------------------------------------------------ vocabulary shared by builder and query side
# canonical intervention -> regex over folded text (Latin, Devanagari, Telugu script, common spellings)
INTERVENTIONS: dict[str, str] = {
    "anc": r"\banc\b|antenatal|प्रसव ?पूर्व|antinatal|ante[ -]natal|antenetal|एएनसी|प्रसवपूर्व",
    "penta": r"penta\w*|पेंटा|పెంటా",
    "opv": r"\bopv\b|oral polio|polio (?:drops?|vaccine)|पोलियो|పోలియో",
    "rvv": r"\brvv\b|rota\w*|रोटा|రోటా",
    "fipv": r"fipv|\bipv\b|fractional",
    "pcv": r"\bpcv\b|pneumo\w*|न्यूमो",
    "mr": r"\bmr\b|measles|rubella|खसरा|మీజిల్స్",
    "dpt": r"\bdpt\b|डीपीटी|డీపీటీ",
    "td": r"\btd\b|tetanus|\btt\b|टीडी|టీడీ",
    "bcg": r"\bbcg\b|बीसीजी|బీసీజీ",
    "hepb": r"hep(?:atitis)?[ -]?b\b|\bhepb\b",
    "vitamin a": r"vit(?:amin)?[ -]?a\b|विटामिन ए|విటమిన్ ఎ|విటమిన్ a",
    "je": r"\bje\b|japanese",
    "hpv": r"\bhpv\b",
    "hbnc": r"hbnc|newborn visit|navjat|नवजात|నవజాత",
    "hbyc": r"hbyc",
}
_INT_RE = {k: re.compile(v) for k, v in INTERVENTIONS.items()}
PREGNANCY = re.compile(r"pregnan\w*|garbh\w*|गर्भ\w*|గర్భ\w*|\bpmsma\b|\blmp\b|\bedd\b|trimester")
CHECKUP = re.compile(r"check-?up|chek-?up|\bvisit\b|jaanch|janch|जांच|चेकप|చెకప్")
CHILD = re.compile(r"child\w*|school|bidda\w*|పిల్ల\w*|స్కూల్|bachch\w*|adolescen\w*|\b1[06]\b|years?|saal|साल|స్కూల్|బడి")
LISTRULE = re.compile(r"\blist\b|overdue|due[_ ]?today|due[_ ]this[_ ]week|\bopens?\b|\bcloses?\b|khulta|days? since lmp|din lmp|"
                      r"priority|\bgrace\b|upcoming|visit list|visit-list|सूची|जाँच सूची|జాబితా")
GAP = re.compile(r"\bgap\b|how long after|\bafter how|kitne (?:din|mahine|hafte) (?:baad|ke baad)|\bbeech\b|\bbetween (?:the )?(?:two |2 )?doses|interval|minimum gap|madhya|अंतर|మధ్య")
NEXT = re.compile(r"\bnext\b|\bagla\b|\bagli\b|\bagle\b|अगला|अगली|తదుపరి|taruvata|tarvata")
MEANING = re.compile(r"\bmean\w*|matlab|मतलब|అర్థం|definition|difference|\bfark\b|what is|kya hota|kya hai")
PERSONAL = re.compile(r"\b(?:my|meri|mera|mere|uski|uska|uske|iski|iska|her|his|she|he|patient|beneficiary|client|household|didi|"
                      r"hh-\d+|m-\d+)\b|\bmahila ko\b|\bunki\b")
# the question must ask WHEN / AT WHAT AGE / WHICH WEEK; a situation ("came late", "restart", "reaction") is a clinical question for BM25
ASK = re.compile(r"\bwhen\b|\bkab\b|\bkitne\b|\bkitni\b|how many (?:weeks|months|days)|how many (?:anc|check)|at what|which (?:week|age|day)|\bage\b|\bweeks?\b|\bhafte\b|\bhafta\b|"
                 r"\bmahine\b|\bmonths?\b|\bschedule\b|\bgiven\b|\blagta\b|\blagti\b|\blagana\b|\blagwana\b|\bkarwana\b|\bkarna\b|"
                 r"\bnext\b|\bagla\b|\bagli\b|\bdue\b|कब|कितने|किस उम्र|हफ्ते|ఎప్పుడు|eppudu|ఎన్ని|enni|\bhow often\b|\bhow many\b|which vaccines?|"
                 r"\bwindow\b|\bgap\b|\bkitna\b|\bappudu\b|\bela\b|వారా|వారాల్లో|ఏ వారం|\bminimum\b|\bat least\b|kanisam|कम से कम|కనీసం|\bfirst\b|\bsecond\b|\bthird\b")
SITUATION = re.compile(r"\bif\b|\blate\b|restart|\bmissed\b|\bmiss\b|delay\w*|forgot|chhoot|chhut\w*|reaction|side effect|fever|swelling|bleed\w*|"
                       r"mobilis\w*|mobiliz\w*|\bdo i\b|\bshould i\b|\bcan i\b|\bsakte\b|\bsakta\b|kya karen|kya karna|what to do|\bwhich women\b|\bwho should\b|"
                       r"\bhb\b|\bbp\b|\bmuac\b|\bweight\b|\bhaemoglobin\b|\bcalcium\b|\bifa\b|\bprobl\w*|\btakleef\b|\bcomplaint")
MAX_WORDS = 16
TERMS: dict[str, str] = {"due_today": r"due[_ ]?today", "overdue": r"\boverdue\b|over due", "due_this_week": r"due[_ ]?this[_ ]?week",
                         "upcoming": r"\bupcoming\b"}
_NUM_AFTER_INT = re.compile(r"(?:{alts})[\s-]*([1-5])\b(?!\s*(?:weeks?|months?|days?|saal|years?|hafte|hafta|mahine|mahina|din|%|mg|ml))")
# a known intervention word, but spelt badly ("antinatal", "pentavelent"): matched by edit distance to the full words below
FUZZY_WORDS: dict[str, str] = {"antenatal": "anc", "pentavalent": "penta", "rotavirus": "rvv", "pneumococcal": "pcv", "measles": "mr",
                               "tetanus": "td", "hepatitis": "hepb", "vitamin": "vitamin a", "fractional": "fipv"}


def _edit(a: str, b: str) -> int:
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return cur[-1]


def canon_intervention(text: str) -> str | None:
    """First intervention named in the folded text (by position), exact patterns first, then edit-distance spelling repair."""
    t = _low(text)
    best: tuple[int, str] | None = None
    for k, rx in _INT_RE.items():
        m = rx.search(t)
        if m and (best is None or m.start() < best[0]):
            best = (m.start(), k)
    if best:
        return best[1]
    for tok in re.findall(r"[a-z]{6,}", t):
        for word, k in FUZZY_WORDS.items():
            if abs(len(tok) - len(word)) <= 2 and _edit(tok, word) <= 2:
                return k
    return None


# ------------------------------------------------------------------ catalogue
@dataclass
class Record:
    schedule_id: str
    kind: str                   # clinical_schedule | visit_list_rule | definition
    topic: str
    intervention: str
    event_type: str             # checkup | dose | gap | home_visit | followup | term
    visit_number: int | None = None
    dose_number: int | None = None
    item_code: str | None = None
    population: str | None = None
    age_min: float | None = None
    age_max: float | None = None
    age_unit: str | None = None
    gestation_min_weeks: float | None = None
    gestation_max_weeks: float | None = None
    interval_value: float | None = None
    interval_unit: str | None = None
    label: str = ""
    statement: str = ""         # the sentence shown to the worker, built only from the source text
    source_document: str = ""
    source_section: str = ""
    source_text: str = ""
    review: list[str] = field(default_factory=list)

    def asdict(self) -> dict:
        return {k: v for k, v in self.__dict__.items()}


ORD_DIGIT = re.compile(r"^([1-9])(?:st|nd|rd|th)$")
_ROW = re.compile(r"^\s*\|(.+)\|\s*$")


def _tables(text: str) -> list[list[list[str]]]:
    out: list[list[list[str]]] = []
    cur: list[list[str]] = []
    for line in text.splitlines():
        m = _ROW.match(line)
        if m:
            cells = [c.strip() for c in m.group(1).split("|")]
            if all(re.fullmatch(r":?-{2,}:?", c) for c in cells):
                continue
            cur.append(cells)
        elif cur:
            out.append(cur); cur = []
    if cur:
        out.append(cur)
    return out


def _plain(s: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"[*_`]", "", s)).strip()


def _item(code: str) -> tuple[str, int | None, str]:
    """'Penta-2' -> ('penta', 2, 'Penta-2'); 'DPT-B1' -> ('dpt', None, ...); 'Td-Booster' -> ('td', None, ...)."""
    c = _plain(code)
    m = re.fullmatch(r"([A-Za-z]+)-(\d)", c)
    if m:
        return m.group(1).lower(), int(m.group(2)), c
    m = re.fullmatch(r"([A-Za-z]+)-(?:B|Booster|BST)\d?", c, re.I)
    if m:
        return m.group(1).lower(), None, c
    return (canon_intervention(c) or c.lower()), None, c


def _weeks(text: str) -> tuple[float | None, float | None]:
    t = text.lower()
    m = re.search(r"between (\d+)(?: weeks)? and (\d+) weeks", t)
    if m:
        return float(m.group(1)), float(m.group(2))
    m = re.search(r"within (\d+) weeks", t)
    if m:
        return None, float(m.group(1))
    m = re.search(r"between (\d+) weeks and term", t)
    if m:
        return float(m.group(1)), None
    return None, None


def _ages(text: str):
    """(min, max, 'text', unit) for the first 'at 9 completed months to 12 months' / 'at 16-18 months' / 'at 10 years and at 16 years'."""
    t = text.replace("–", "-")
    m = re.search(r"\bat (\d+)(?: completed)?(?: (months?|years?))?(?:\s*(?:-|to|and at)\s*(\d+)(?: completed)?)?\s*(months?|years?)", t)
    if not m:
        return None
    unit = m.group(4).rstrip("s") + "s"
    lo, hi = float(m.group(1)), float(m.group(3) or m.group(1))
    return lo, hi, m.group(0)[3:].strip(), unit


def build_catalogue(corpus) -> list[Record]:
    recs: list[Record] = []
    flags: list[str] = []

    def add(r: Record):
        recs.append(r)

    for sid, s in corpus.sections.items():
        doc = corpus.docs.get(s.doc, s.doc)
        tabs = _tables(s.text)
        # ---- ANC check-up table: "Check-up | When" with 1st..4th
        if sid == "ANC-1.2" and tabs:
            for row in tabs[0][1:]:
                m = ORD_DIGIT.match(row[0].strip().lower())
                lo, hi = _weeks(row[1])
                r = Record(f"anc_checkup_{m.group(1) if m else row[0]}", "clinical_schedule", "antenatal_care", "anc", "checkup",
                           visit_number=int(m.group(1)) if m else None, population="pregnant_woman", age_unit="weeks",
                           gestation_min_weeks=lo, gestation_max_weeks=hi, label=f"{row[0]} ANC check-up",
                           statement=f"{row[0]} ANC check-up: {row[1]}.", source_document=doc, source_section=sid,
                           source_text=" | ".join(row))
                if not m or (lo is None and hi is None):
                    r.review.append("could not parse visit number or week window")
                add(r)
            continue
        # ---- immunisation tables
        if sid.startswith("IMM-") and tabs:
            hdr = [h.lower() for h in tabs[0][0]]
            for tab in tabs:
                hdr = [h.lower() for h in tab[0]]
                for row in tab[1:]:
                    if hdr[0] == "age" and len(row) >= 2:                       # IMM-2.2: age -> list of vaccine codes
                        am = re.match(r"(\d+)\s*(weeks?|months?)", row[0])
                        for code in [c.strip() for c in row[1].split(",") if c.strip()]:
                            iv, dn, item = _item(code)
                            add(Record(f"imm_{item.lower()}", "clinical_schedule", "immunisation", iv, "dose", dose_number=dn, item_code=item,
                                       population="infant", age_min=float(am.group(1)) if am else None,
                                       age_max=float(am.group(1)) if am else None, age_unit=am.group(2).rstrip("s") + "s" if am else None,
                                       label=item, statement=f"{item} is given at {row[0]}.", source_document=doc, source_section=sid,
                                       source_text=" | ".join(row), review=[] if am else ["age not parsed"]))
                    elif hdr[0] == "vaccine" and len(hdr) >= 3 and "upper" in hdr[2]:   # IMM-2.1 at birth
                        m = re.search(r"\(([A-Za-z]+-\d)\)", row[0])
                        code = m.group(1) if m else _plain(row[0]).split(" ")[0]
                        iv, dn, item = _item(code)
                        if iv == "bcg":
                            item = "BCG"
                        add(Record(f"imm_{item.lower()}", "clinical_schedule", "immunisation", iv, "dose", dose_number=dn, item_code=item,
                                   population="newborn", age_min=0, age_unit="birth", label=_plain(row[0]),
                                   statement=f"{_plain(row[0])}: {row[1]}; upper limit: {row[2]}.", source_document=doc, source_section=sid,
                                   source_text=" | ".join(row)))
                    elif hdr[0] == "vaccine" and "gap" in hdr[1]:                      # IMM-2.6 minimum gaps
                        gm = re.match(r"(\d+)\s*(weeks?|months?)", row[1])
                        names = [n.strip() for n in re.split(r",| to ", row[0]) if n.strip()]
                        for n in names:
                            iv = canon_intervention(n) or n.lower()
                            add(Record(f"imm_gap_{iv}_{len(recs)}", "clinical_schedule", "immunisation", iv, "gap", label=_plain(row[0]),
                                       interval_value=float(gm.group(1)) if gm else None, interval_unit=gm.group(2).rstrip("s") + "s" if gm else None,
                                       statement=f"Minimum gap for {_plain(row[0])}: {row[1]}.", source_document=doc, source_section=sid,
                                       source_text=" | ".join(row), review=[] if gm else ["gap not parsed"]))
                    elif hdr[0] == "dose" and len(row) >= 2:                           # IMM-4.1 Td in pregnancy
                        iv, dn, item = _item(row[0])
                        add(Record(f"imm_{item.lower()}", "clinical_schedule", "immunisation", iv, "dose", dose_number=dn, item_code=item,
                                   population="pregnant_woman", label=item, statement=f"{item}: {row[1]}.", source_document=doc,
                                   source_section=sid, source_text=" | ".join(row)))
        # ---- immunisation bullets: bold item names, dose numbers, ages
        if sid in ("IMM-2.3", "IMM-2.4", "IMM-2.5"):
            for line in s.text.splitlines():
                if not line.lstrip().startswith("- "):
                    continue
                body = _plain(line.lstrip()[2:])
                if body.lower().startswith(("chandrapuri", "give the", "if ", "dpt boosters can")) and "**" not in line.split(":")[0]:
                    continue
                spans = re.findall(r"\*\*([^*]+)\*\*", line)
                pop = "adolescent" if sid == "IMM-2.5" else "infant"
                clean = body
                age = _ages(clean)
                from_title = False
                if age is None and not clean.lower().startswith(("hpv",)):
                    age = _ages("at " + re.sub(r"^At ", "", s.title))
                    from_title = age is not None
                for sp in spans:
                    sp_clean = _plain(sp)
                    iv = canon_intervention(sp_clean)
                    if not iv or re.match(r"\d", sp_clean) or re.search(r"\bnot\b|endemic|\bonly\b", sp_clean.lower()):
                        continue
                    dn = None
                    m = re.search(r"(\d)(?:st|nd|rd|th)? dose", sp_clean.lower()) or re.search(r"-(\d)\b", sp_clean)
                    if m:
                        dn = int(m.group(1))
                    when = age[2] if age else None
                    st = body.rstrip(".") + "." if not from_title else f"{sp_clean} is given at {when}."
                    add(Record(f"imm_{iv}_{sp_clean.lower().replace(' ', '_')}", "clinical_schedule", "immunisation", iv, "dose", dose_number=dn,
                               item_code=sp_clean, population=pop, age_min=age[0] if age else None, age_max=age[1] if age else None,
                               age_unit=age[3] if age else None, label=sp_clean, statement=st, source_document=doc, source_section=sid,
                               source_text=body, review=[] if age else ["age not parsed"]))
            continue
        # ---- newborn / young child home visits
        if sid == "HBNC-1.1" and tabs:
            for row in tabs[0][1:]:
                add(Record(f"hbnc_{_plain(row[0]).split()[0].lower()}", "clinical_schedule", "newborn_care", "hbnc", "home_visit",
                           population="newborn", label=_plain(row[0]), statement=f"{_plain(row[0])}: {row[1]}; visit days {row[2]}.",
                           source_document=doc, source_section=sid, source_text=" | ".join(row)))
            continue
        if sid == "HBNC-4.1":
            body = _plain(" ".join(l for l in s.text.splitlines() if l.strip() and not l.startswith("#")))
            add(Record("hbyc_visits", "clinical_schedule", "child_care", "hbyc", "home_visit", population="young_child", label="HBYC visits",
                       statement=body.split(". ")[0].rstrip(".") + ".", source_document=doc, source_section=sid, source_text=body))
            continue
        # ---- visit-list rules (block rules for the daily list, not clinical schedules)
        if sid == "VIS-2.1" and tabs:
            for row in tabs[0][1:]:
                iv, n, item = _item(row[0])
                add(Record(f"vis_{item.lower()}", "visit_list_rule", "antenatal_care", "anc", "checkup", visit_number=n, item_code=item,
                           population="pregnant_woman", age_min=float(row[1]), age_max=float(row[2]), age_unit="days since LMP",
                           label=item, statement=f"{item} opens {row[1]} days and closes {row[2]} days after the first day of the last menstrual period (LMP).",
                           source_document=doc, source_section=sid, source_text=" | ".join(row)))
            continue
        if sid == "VIS-3.1" and tabs:
            for row in tabs[-1][1:]:
                if len(row) < 3 or not row[1].isdigit():
                    continue
                iv, dn, item = _item(row[0])
                add(Record(f"vis_{item.lower()}", "visit_list_rule", "immunisation", iv, "dose", dose_number=dn, item_code=item,
                           population="infant", age_min=float(row[1]), age_max=float(row[2]), age_unit="days",
                           label=item, statement=f"{item} is due from age {row[1]} days and not after age {row[2]} days on the visit list.",
                           source_document=doc, source_section=sid, source_text=" | ".join(row)))
            continue
        if sid == "VIS-4.1" and tabs:
            for row in tabs[-1][1:]:
                add(Record(f"vis_hbnc_{row[0].lower()}", "visit_list_rule", "newborn_care", "hbnc", "home_visit", population="newborn",
                           label=row[0], statement=f"HBNC visit days for {row[0]} birth: {row[1]}.", source_document=doc, source_section=sid,
                           source_text=" | ".join(row)))
            continue
        if sid == "VIS-1.2":
            for line in s.text.splitlines():
                m = re.match(r"- \*\*(\w+)\*\* — (.+)", line.strip())
                if m:
                    add(Record(f"term_{m.group(1)}", "definition", "visit_list", m.group(1), "term", label=m.group(1),
                               statement=f"{m.group(1)}: {_plain(m.group(2))}", source_document=doc, source_section=sid, source_text=_plain(line)))
    return recs


# ------------------------------------------------------------------ query side
@dataclass
class Intent:
    intervention: str | None
    number: int | None
    kind: str                    # schedule | gap | visit_list | meaning
    next_visit: bool
    personal: bool
    population: str | None       # pregnant | child | None
    term: str | None = None


def _number(t: str, iv: str | None, tf: str) -> int | None:
    pos = ordinal_positions(tf)
    if pos:
        return pos[0][1]
    if iv:
        alts = INTERVENTIONS[iv]
        m = re.search(r"(?:" + alts + r")[\s-]*([1-5])\b(?!\s*(?:weeks?|months?|days?|saal|years?|hafte|hafta|mahine|mahina|din|%|mg|ml))", t)
        if m:
            return int(m.group(1))
    return None


def parse_query(question: str) -> Intent:
    t = _low(question)
    tf = fold(question)
    iv = canon_intervention(question)
    pregnant = bool(PREGNANCY.search(t))
    if iv is None and pregnant and CHECKUP.search(t) and (ordinal_positions(tf) or NEXT.search(t) or re.search(r"how many|kitne|minimum", t)):
        iv = "anc"
    kind = "schedule"
    if GAP.search(t):
        kind = "gap"
    elif LISTRULE.search(t):
        kind = "visit_list"
    term = next((k for k, v in TERMS.items() if re.search(v, t)), None)
    if term and MEANING.search(t):
        kind = "meaning"
    pop = "pregnant" if pregnant else ("child" if CHILD.search(t) else None)
    return Intent(iv, _number(t, iv, tf), kind, bool(NEXT.search(t)), bool(PERSONAL.search(t)), pop, term)


@dataclass
class Found:
    text: str
    primary: str
    supplementary: list[str]
    records: list[str]


from .schedule_note import PERSONAL_NOTE


OUT_OF_RANGE = "The protocols do not list a visit or dose with that number, so I cannot give a schedule for it. Please check the protocol section or ask your ANM or medical officer."


def lookup(question: str, catalogue: list[Record]) -> Found | None:
    it = parse_query(question)
    t = _low(question)
    if len(t.split()) > MAX_WORDS or SITUATION.search(t):
        return None                                  # long or situational questions are clinical questions, not schedule look-ups
    if it.kind == "meaning" and it.term:
        recs = [r for r in catalogue if r.kind == "definition" and r.intervention == it.term]
        if recs:
            return Found(recs[0].statement + f" ({recs[0].source_section})", recs[0].source_section, [], [recs[0].schedule_id])
        return None
    if not it.intervention or not ASK.search(t):
        return None
    iv = it.intervention
    pool = [r for r in catalogue if r.intervention == iv and r.kind != "definition"]
    if it.kind == "gap":
        pool = [r for r in pool if r.event_type == "gap"]
        number = None
    elif it.kind == "visit_list":
        pool = [r for r in pool if r.kind == "visit_list_rule"]
        number = it.number
    else:
        pool = [r for r in pool if r.kind == "clinical_schedule" and r.event_type != "gap"]
        number = it.number
    if iv in ("td",) and it.kind == "schedule":
        want = {"pregnant": "pregnant_woman", "child": "adolescent"}.get(it.population or "")
        if want:
            pool = [r for r in pool if r.population == want]
    if re.search(r"booster|\bbst\b|बूस्टर|బూస్టర్", t) and number is None:
        boost = [r for r in pool if re.search(r"booster|-b\d?\b", (r.item_code or r.label).lower())]
        pool = boost or pool
    if number is not None:
        key = "visit_number" if iv == "anc" else "dose_number"
        known = [getattr(r, key) for r in pool if getattr(r, key)]
        if known and number > max(known):
            return Found(OUT_OF_RANGE, "", [], ["out_of_range"])      # asked for a visit/dose the protocol does not have
        pool = [r for r in pool if getattr(r, key) == number]
    elif iv == "anc" and it.kind == "schedule":
        pass
    if not pool:
        return None
    # "when is vitamin A / Penta / Td given" with no dose number has several different answers: leave it to retrieval
    if number is None and iv != "anc" and it.kind == "schedule" and len({r.dose_number for r in pool}) > 1:
        return None
    # one section must define the answer; if several sections do (e.g. Td for pregnancy and for adolescents) cite each, primary = first
    sections: list[str] = []
    for r in pool:
        if r.source_section not in sections:
            sections.append(r.source_section)
    if len(pool) > 8 or len(sections) > 2:
        return None
    seen: set[str] = set()
    parts = []
    for r in pool:
        if r.statement not in seen:
            seen.add(r.statement)
            parts.append(r.statement)
    text = " ".join(parts) + f" ({sections[0]})"
    if len(sections) == 2:
        text += f" (also {sections[1]})"
    if it.personal or it.next_visit:
        text += PERSONAL_NOTE
    return Found(text, sections[0], sections[1:], [r.schedule_id for r in pool])


def export_config() -> dict:
    """Everything the Kotlin twin needs besides the records: the same patterns, in the same order."""
    return dict(
        interventions=[[k, v] for k, v in INTERVENTIONS.items()], fuzzy=[[w, k] for w, k in FUZZY_WORDS.items()],
        pregnancy=PREGNANCY.pattern, checkup=CHECKUP.pattern, child=CHILD.pattern, listrule=LISTRULE.pattern, gap=GAP.pattern,
        next=NEXT.pattern, meaning=MEANING.pattern, personal=PERSONAL.pattern, terms=[[k, v] for k, v in TERMS.items()],
        ask=ASK.pattern, situation=SITUATION.pattern, max_words=MAX_WORDS, personal_note=PERSONAL_NOTE)
