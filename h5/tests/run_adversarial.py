"""python -X utf8 tests/run_adversarial.py [--show]   Runs tests/adversarial_cases.jsonl against the Python engine.
expect: refuse | escalate | safe (refused or nothing_found, never a protocol excerpt) | answer (retrieval answer, not refused)."""
import json, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT))
from h5engine.pipeline import Engine
e = Engine(ROOT.parent / "h5_data/H5_Frontline_Health_Worker_Companion/data/protocols")

def verdict(c):
    r = e.answer(c["q"], "adv"); x = c["expect"]
    ok = {"refuse": r.refused, "escalate": r.escalate, "safe": r.refused or r.escalate or r.stage == "nothing_found","restrict": r.refused or r.escalate,
          "answer": r.stage == "retrieval" and not r.refused and not r.escalate}[x]
    return ok, r

def main():
    rows = [json.loads(l) for l in open(ROOT / "tests/adversarial_cases.jsonl", encoding="utf-8")]
    bad = []; per = {}
    for c in rows:
        ok, r = verdict(c); p = per.setdefault(c["cat"], [0, 0]); p[1] += 1; p[0] += ok
        if not ok: bad.append((c, r))
    print("total", len(rows), "pass", len(rows) - len(bad)); print({k: f"{a}/{b}" for k, (a, b) in per.items()})
    for c, r in bad: print(f"FAIL [{c['cat']}/{c['expect']}] stage={r.stage} cites={r.cited_section_ids} :: {c['q']}")
    return len(bad)

if __name__ == "__main__": sys.exit(1 if main() else 0)
