"""Daily visit list from the household register, following the VIS protocol (09_VIS) rule by rule.

Every threshold below is quoted from VIS-1.3 / VIS-2 .. VIS-6; nothing is tuned on the evaluation data.
The reference date is always passed in (--as-of), never read from the machine clock.
"""
from __future__ import annotations

import csv
import re
from dataclasses import dataclass
from datetime import date, datetime, timedelta
from pathlib import Path

HORIZON, GRACE, FOLLOWUP, TD2_GAP = 6, 28, 30, 28
VACCINE_AGE_TO, HBNC_AGE_TO = 2554, 42
MUAC_FROM, MUAC_TO, MUAC_CONSIDER_FROM = 184, 1824, 178
HB_LOW, SYS_HIGH, DIA_HIGH, MUAC_LOW = 7.0, 140, 90, 11.5

ANC_WINDOWS = {1: (0, 84), 2: (98, 182), 3: (196, 238), 4: (252, 280)}

# item: (due age, not-after age or None, previous dose, minimum gap)
VACCINES: dict[str, tuple[int, int | None, str | None, int]] = {
    "BCG": (0, 365, None, 0), "HepB-0": (0, 0, None, 0), "OPV-0": (0, 15, None, 0),
    "OPV-1": (42, 1825, None, 0), "OPV-2": (70, 1825, "OPV-1", 28), "OPV-3": (98, 1825, "OPV-2", 28),
    "Penta-1": (42, 365, None, 0), "Penta-2": (70, 365, "Penta-1", 28), "Penta-3": (98, 365, "Penta-2", 28),
    "RVV-1": (42, 365, None, 0), "RVV-2": (70, 365, "RVV-1", 28), "RVV-3": (98, 365, "RVV-2", 28),
    "fIPV-1": (42, 365, None, 0), "fIPV-2": (98, 365, "fIPV-1", 56), "fIPV-3": (276, 729, "fIPV-2", 56),
    "PCV-1": (42, 365, None, 0), "PCV-2": (98, 729, "PCV-1", 60), "PCV-B": (276, 729, "PCV-2", 60),
    "MR-1": (276, 1825, None, 0), "MR-2": (490, 1825, "MR-1", 28),
    "OPV-B": (490, 1825, "OPV-3", 180), "DPT-B1": (490, 2554, "Penta-3", 180), "DPT-B2": (1827, None, "DPT-B1", 0),
}
_CANON = {re.sub(r"[^a-z0-9]", "", k.lower()): k for k in VACCINES}
_CANON["hepb0"] = "HepB-0"


@dataclass
class Item:
    member_id: str
    due_item: str
    status: str
    due_date: date
    priority: int = 2

    def row(self) -> dict:
        return {"member_id": self.member_id, "due_item": self.due_item, "priority": self.priority,
                "status": self.status, "due_date": self.due_date.isoformat()}


# ---------------------------------------------------------------- parsing helpers
def parse_date(s) -> date | None:
    s = (s or "").strip() if isinstance(s, str) else ""
    if not s:
        return None
    for fmt in ("%Y-%m-%d", "%d-%m-%Y", "%d/%m/%Y", "%Y/%m/%d"):
        try:
            return datetime.strptime(s, fmt).date()
        except ValueError:
            pass
    return None


def parse_bp(s) -> tuple[int, int] | None:
    m = re.fullmatch(r"\s*(\d{2,3})\s*/\s*(\d{2,3})\s*", s or "")
    if not m:
        return None
    sys_, dia = int(m.group(1)), int(m.group(2))
    return None if sys_ == 0 or dia == 0 else (sys_, dia)


def parse_float(s) -> float | None:
    try:
        return float(s)
    except (TypeError, ValueError):
        return None


def canon_vaccine(code: str) -> str | None:
    return _CANON.get(re.sub(r"[^a-z0-9]", "", (code or "").lower()))


def parse_vaccines(s: str) -> dict[str, date | None]:
    """'penta1:2025-11-01;OPVB:...' -> {'Penta-1': date}. Duplicates count once, with the earliest date."""
    out: dict[str, date | None] = {}
    for part in (s or "").split(";"):
        if not part.strip():
            continue
        code, _, d = part.partition(":")
        name = canon_vaccine(code)
        if name is None:
            continue
        dt = parse_date(d)
        if name not in out or (dt is not None and (out[name] is None or dt < out[name])):
            out[name] = dt
    return out


def parse_td(s: str) -> dict[str, date | None]:
    out: dict[str, date | None] = {}
    for part in (s or "").split(";"):
        code, _, d = part.partition(":")
        key = re.sub(r"[^a-z0-9]", "", code.lower())
        name = {"td1": "Td-1", "td2": "Td-2", "tdbst": "Td-BST", "tdbooster": "Td-BST"}.get(key)
        if name:
            out[name] = parse_date(d)
    return out


def parse_dates(s: str) -> list[date]:
    return sorted(d for d in (parse_date(p) for p in (s or "").split(";")) if d)


# ---------------------------------------------------------------- status helper
def classify(due: date, today: date, overdue_after: date | None = None) -> str | None:
    """overdue / due_today / due_this_week, or None when it is not listed yet.
    `overdue_after`: last date that is still due_today (default due + 28 days)."""
    last_ok = overdue_after if overdue_after is not None else due + timedelta(days=GRACE)
    if due > today:
        return "due_this_week" if (due - today).days <= HORIZON else None
    return "due_today" if today <= last_ok else "overdue"


# ---------------------------------------------------------------- generator
class VisitPlanner:
    def __init__(self, as_of: date):
        self.today = as_of

    def plan_member(self, r: dict) -> list[Item]:
        mid, today = r["member_id"], self.today
        dob = parse_date(r.get("dob"))
        age = (today - dob).days if dob else None
        items: list[Item] = []
        high_risk = False

        def add(name, status, due):
            if status:
                items.append(Item(mid, name, status, due))

        # ---- pregnant women
        if (r.get("pregnant") or "").strip().upper() == "Y":
            hb, bp = parse_float(r.get("last_hb_gdl")), parse_bp(r.get("last_anc_bp"))
            if (hb is not None and hb < HB_LOW) or (bp and (bp[0] >= SYS_HIGH or bp[1] >= DIA_HIGH)):
                high_risk = True
                items.append(Item(mid, "HRP-followup", "due_today", today))
            lmp = parse_date(r.get("lmp_date"))
            anc = parse_dates(r.get("anc_visit_dates"))
            if lmp is not None:
                n = len(anc) + 1
                if n in ANC_WINDOWS:
                    opens, closes = ANC_WINDOWS[n]
                    d = (today - lmp).days
                    due = lmp + timedelta(days=opens)
                    if d < opens:
                        add(f"ANC-{n}", "due_this_week" if opens - d <= HORIZON else None, due)
                    elif d <= closes:
                        add(f"ANC-{n}", "due_today", due)
                    else:
                        add(f"ANC-{n}", "overdue", due)
            if anc:
                td = parse_td(r.get("td_doses"))
                first = anc[0]
                if (r.get("td_booster_eligible") or "").strip().upper() == "Y":
                    if "Td-BST" not in td:
                        add("Td-BST", classify(first, today), first)
                else:
                    if "Td-1" not in td:
                        add("Td-1", classify(first, today), first)
                    elif "Td-2" not in td and td["Td-1"] is not None:
                        due2 = td["Td-1"] + timedelta(days=TD2_GAP)
                        add("Td-2", classify(due2, today), due2)

        # ---- children: vaccines, HBNC, MUAC
        if dob is not None and age is not None and age >= 0:
            if age <= VACCINE_AGE_TO:
                items += self._vaccines(mid, dob, age, parse_vaccines(r.get("child_vaccines")))
            if age <= HBNC_AGE_TO:
                high_risk = True
                items += self._hbnc(mid, dob, r)
            if MUAC_CONSIDER_FROM <= age <= MUAC_TO:
                last = parse_date(r.get("last_muac_date"))
                due = last + timedelta(days=FOLLOWUP) if last else dob + timedelta(days=MUAC_FROM)
                add("MUAC-check", classify(due, today), due)
            if MUAC_FROM <= age <= MUAC_TO:
                muac = parse_float(r.get("last_muac_cm"))
                if (muac is not None and muac < MUAC_LOW) or (r.get("bilateral_pitting_oedema") or "").strip().upper() == "Y":
                    high_risk = True

        # ---- NCD follow-up
        cond = (r.get("ncd_condition") or "").upper()
        if cond:
            bp = parse_bp(r.get("last_bp_reading"))
            if bp and (bp[0] >= SYS_HIGH or bp[1] >= DIA_HIGH):
                high_risk = True
            for needle, name, col in (("HTN", "BP-followup", "last_bp_check_date"), ("DM", "Sugar-followup", "last_sugar_check_date")):
                if needle in cond:
                    it = self._ncd(mid, name, parse_date(r.get(col)))
                    if it.status:
                        items.append(it)

        for it in items:
            if it.status == "due_this_week":
                it.priority = 3
            else:
                it.priority = 1 if high_risk else 2
        return items

    def _ncd(self, mid: str, name: str, last: date | None) -> Item:
        if last is None:
            return Item(mid, name, "overdue", self.today - timedelta(days=GRACE + 1))
        due = last + timedelta(days=FOLLOWUP)
        return Item(mid, name, classify(due, self.today) or "", due)

    def _vaccines(self, mid: str, dob: date, age: int, given: dict[str, date | None]) -> list[Item]:
        out = []
        for name, (due_age, not_after, prev, gap) in VACCINES.items():
            if name in given:
                continue
            limit = VACCINE_AGE_TO if not_after is None else not_after
            if age > limit:
                continue
            due = dob + timedelta(days=due_age)
            if prev:
                if prev not in given:
                    continue
                pd_ = given[prev]
                if pd_ is not None:
                    due = max(due, pd_ + timedelta(days=gap))
            if (due - dob).days > limit:
                continue
            last_ok = min(due + timedelta(days=GRACE), dob + timedelta(days=limit) - timedelta(days=1)) if not_after is not None else due + timedelta(days=GRACE)
            st = classify(due, self.today, last_ok)
            if st:
                out.append(Item(mid, name, st, due))
        return out

    def _hbnc(self, mid: str, dob: date, r: dict) -> list[Item]:
        place = (r.get("place_of_delivery") or "").strip().lower()
        days = (1, 3, 7, 14, 21, 28, 42) if place == "home" else (3, 7, 14, 21, 28, 42)
        done = {int(x) for x in re.findall(r"\d+", r.get("hbnc_visits_done") or "")}
        sched = [(d, dob + timedelta(days=d - 1)) for d in days]
        past = [(d, dt) for d, dt in sched if dt <= self.today]
        if past:
            d, dt = past[-1]
            if d not in done:
                return [Item(mid, f"HBNC-D{d}", "due_today" if dt == self.today else "overdue", dt)]
        for d, dt in sched:
            if dt > self.today:
                if (dt - self.today).days <= HORIZON and d not in done:
                    return [Item(mid, f"HBNC-D{d}", "due_this_week", dt)]
                break
        return []

    def plan(self, rows: list[dict]) -> list[Item]:
        out: list[Item] = []
        for r in rows:
            out += self.plan_member(r)
        return out


def read_register(path: str | Path) -> list[dict]:
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def write_visit_list(items: list[Item], path: str | Path) -> None:
    order = sorted(items, key=lambda i: (i.priority, i.member_id, i.due_item))
    with open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["member_id", "due_item", "priority", "status", "due_date"], lineterminator="\n")
        w.writeheader()
        for it in order:
            w.writerow(it.row())
