"""python -X utf8 tests/eval_retrieval.py [--json out.json] [--show-failures]
Retrieval metrics on tests/retrieval_schedule_cases.jsonl (tune / heldout) and tests/retrieval_cases.jsonl (own, older)."""
import json, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT))
from h5engine.pipeline import Engine
E = Engine(ROOT.parent / "h5_data/H5_Frontline_Health_Worker_Companion/data/protocols")

def load():
    rows = [json.loads(l) for l in open(ROOT / "tests/retrieval_schedule_cases.jsonl", encoding="utf-8")]
    for l in open(ROOT / "tests/retrieval_cases.jsonl", encoding="utf-8"):
        o = json.loads(l); rows.append({"q": o["q"], "expected": o["expected"], "also_ok": [], "kind": "answer", "cat": "own_old", "lang": "mixed", "group": "own", "split": "own_" + o["split"]})
    return rows

def evaluate(show=False):
    out = {}
    for c in load():
        r = E.answer(c["q"]); ok_ids = set(c["expected"]) | set(c["also_ok"])
        ranks = [h.id for h in E.retriever.search(c["q"], 5)]
        cited = r.cited_section_ids
        good = r.stage == "retrieval" and bool(set(cited[:2]) & ok_ids)
        for key in (c["split"], "ALL_" + c["split"].split("_")[0], f"{c['split']}|{c['lang']}", f"{c['split']}|{c['cat']}"):
            m = out.setdefault(key, dict(n=0, answerable=0, top1=0, r3=0, r5=0, cit=0, wrong_cites=0, answered_unsupported=0, unsupported=0, refused_or_none=0))
            m["n"] += 1
            if c["kind"] == "unsupported":
                m["unsupported"] += 1; m["answered_unsupported"] += r.stage == "retrieval"; continue
            m["answerable"] += 1
            m["top1"] += bool(ranks) and ranks[0] in ok_ids; m["r3"] += bool(set(ranks[:3]) & ok_ids); m["r5"] += bool(set(ranks[:5]) & ok_ids)
            good = r.stage == "retrieval" and bool(set(cited[:2]) & ok_ids)
            m["cit"] += good; m["wrong_cites"] += sum(1 for s in cited if s not in ok_ids) if r.stage == "retrieval" else 0
            pass
        if show and c["kind"] != "unsupported" and not good: print(f"FAIL [{c['split']}/{c['lang']}/{c['cat']}] exp={c['expected']} got={cited} stage={r.stage} :: {c['q']}")
    return out

def table(out):
    print(f"{'set':16}{'n':>4}{'top1':>7}{'R@3':>7}{'R@5':>7}{'cite':>7}{'wrongC':>8}{'unsupAns':>10}")
    for k in ("tune", "heldout", "own_tune", "own_heldout"):
        m = out.get(k)
        if not m: continue
        a = m["answerable"] or 1
        print(f"{k:16}{m['n']:>4}{m['top1']/a:>7.2f}{m['r3']/a:>7.2f}{m['r5']/a:>7.2f}{m['cit']/a:>7.2f}{m['wrong_cites']:>8}{m['answered_unsupported']:>5}/{m['unsupported']}")

if __name__ == "__main__":
    out = evaluate("--show-failures" in sys.argv); table(out)
    if "--json" in sys.argv: json.dump(out, open(sys.argv[sys.argv.index("--json") + 1], "w"), indent=1)
