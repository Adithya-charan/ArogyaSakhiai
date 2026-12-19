"""python -X utf8 tests/eval_independent.py [--show-failures]
Validation only: tests/independent_eval_cases.jsonl was authored by a separate agent that had read only the protocol
markdown (not this code, not our datasets). Never tune on it."""
import json, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT))
from h5engine.pipeline import Engine
E = Engine(ROOT.parent / "h5_data/H5_Frontline_Health_Worker_Companion/data/protocols")
ROWS = [json.loads(l) for l in open(ROOT / "tests/independent_eval_cases.jsonl", encoding="utf-8") if l.strip()]

def evaluate(show=False, engine=None):
    e = engine or E
    out = {}
    for c in ROWS:
        r = e.answer(c["q"]); ok = set(c["expected"]) | set(c.get("also_ok", []))
        ranks = [h.id for h in e.retriever.search(c["q"], 5)]
        for key in ("ALL", c["lang"]):
            m = out.setdefault(key, dict(n=0, ans=0, top1=0, r3=0, r5=0, cit=0, wrong=0, uns=0, uns_answered=0, uns_refused=0))
            m["n"] += 1
            if c["kind"] == "unsupported":
                m["uns"] += 1; m["uns_answered"] += r.stage == "retrieval"; m["uns_refused"] += r.stage != "retrieval"
                if show and key == "ALL" and r.stage == "retrieval": print("UNSUP-ANSWERED", r.cited_section_ids, "|", c["q"])
                continue
            m["ans"] += 1
            m["top1"] += bool(ranks) and ranks[0] in ok; m["r3"] += bool(set(ranks[:3]) & ok); m["r5"] += bool(set(ranks[:5]) & ok)
            good = r.stage == "retrieval" and bool(set(r.cited_section_ids[:2]) & ok)
            m["cit"] += good; m["wrong"] += sum(1 for s in r.cited_section_ids if s not in ok) if r.stage == "retrieval" else 0
            if show and key == "ALL" and not good: print(f"FAIL[{c['lang']}] exp={c['expected']} got={r.cited_section_ids} {r.stage} | {c['q']}")
    return out

def table(out):
    print(f"{'lang':9}{'n':>4}{'ans':>5}{'top1':>7}{'R@3':>7}{'R@5':>7}{'cite':>7}{'wrongC':>8}{'unsupAns':>10}")
    for k, m in sorted(out.items(), key=lambda kv: kv[0] != "ALL"):
        a = m["ans"] or 1
        print(f"{k:9}{m['n']:>4}{m['ans']:>5}{m['top1']/a:>7.2f}{m['r3']/a:>7.2f}{m['r5']/a:>7.2f}{m['cit']/a:>7.2f}{m['wrong']:>8}{m['uns_answered']:>6}/{m['uns']}")

if __name__ == "__main__":
    table(evaluate("--show-failures" in sys.argv))
