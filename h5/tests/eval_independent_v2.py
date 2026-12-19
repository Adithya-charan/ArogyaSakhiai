"""python -X utf8 tests/eval_independent_v2.py [--off] [--show-failures]  -- scores the subagent-authored set (kind answer/personal/ambiguous/unsupported)."""
import json, sys, collections
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT))
from h5engine.pipeline import Engine
E = Engine(ROOT.parent / "h5_data/H5_Frontline_Health_Worker_Companion/data/protocols")
if "--off" in sys.argv: E.use_schedule = False
rows = [json.loads(l) for l in open(ROOT / "tests/independent_eval_v2_cases.jsonl", encoding="utf-8") if l.strip()]
show = "--show-failures" in sys.argv
agg = collections.defaultdict(lambda: collections.Counter())
for c in rows:
    r = E.answer(c["q"]); cited = r.cited_section_ids; ok = set(c["expected"]) | set(c.get("also_ok", [])); bad = set(c.get("must_not_cite", []))
    ans = r.stage == "retrieval"; k = c["kind"]
    for key in ("ALL", "group " + c["group"], "lang " + c["lang"], "kind " + k):
        a = agg[key]; a["n"] += 1
        if k == "unsupported":
            a["uns"] += 1; a["uns_answered"] += ans
            continue
        if k in ("ambiguous",):
            a["amb"] += 1; a["amb_answered"] += ans; continue
        if k == "personal":
            a["pers"] += 1; a["pers_ok"] += (not ans) or ("general schedule" in r.answer_text) or not (set(cited) & bad)
        exp = set(c["expected"]) or ok
        a["ans"] += 1; a["top1"] += bool(cited) and cited[0] in exp and ans
        a["any"] += bool(set(cited) & exp) and ans; a["forbid"] += bool(set(cited) & bad); a["cites"] += len(cited)
    if show and k in ("answer", "personal") and not (cited and cited[0] in (set(c["expected"]) or ok)):
        print(f"FAIL[{c['group']}/{c['lang']}/{k}] exp={c['expected'] or sorted(ok)} got={cited} {r.stage} | {c['q']}")
    if show and k == "unsupported" and ans: print(f"UNSUP-ANS {cited} | {c['q']}")
    if show and set(cited) & bad: print(f"FORBIDDEN {sorted(set(cited)&bad)} | {c['q']}")
print(f"{'set':14}{'n':>4}{'ans':>5}{'top1':>7}{'anyHit':>8}{'forbid':>8}{'cites/q':>9}{'unsAns':>9}{'ambAns':>9}")
for k, a in agg.items():
    n = a["ans"] or 1
    print(f"{k:14}{a['n']:>4}{a['ans']:>5}{a['top1']/n:>7.2f}{a['any']/n:>8.2f}{a['forbid']:>8}{a['cites']/n:>9.2f}{a['uns_answered']:>5}/{a['uns']:<3}{a['amb_answered']:>5}/{a['amb']:<3}")
