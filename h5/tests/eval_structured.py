"""python -X utf8 tests/eval_structured.py [--off] [--show-failures]   (--off = structured lookup disabled, i.e. the previous engine)
Scores tests/structured_schedule_cases.jsonl: primary citation first, no forbidden citation, numbers traceable to the cited section,
personal questions get a general schedule plus a note and no invented date, unsupported questions not answered."""
import json, re, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT))
from h5engine.pipeline import Engine
E = Engine(ROOT.parent / "h5_data/H5_Frontline_Health_Worker_Companion/data/protocols")
ROWS = [json.loads(l) for l in open(ROOT / "tests/structured_schedule_cases.jsonl", encoding="utf-8") if l.strip()]
NUM = re.compile(r"\d+(?:\.\d+)?")

def evaluate(engine=None, show=False):
    e = engine or E; out = {}
    for c in ROWS:
        r = e.answer(c["q"]); ok = set(c["primary"]) | set(c["also_ok"]); cited = r.cited_section_ids
        answered = r.stage == "retrieval"
        for key in (c["split"], "ALL", "cat:" + c["cat"], "lang:" + c["lang"]):
            m = out.setdefault(key, dict(n=0, ans=0, prim=0, forbid=0, cites=0, untrace=0, uns=0, uns_ans=0, pers=0, pers_ok=0))
            m["n"] += 1
            if c["kind"] == "unsupported":
                m["uns"] += 1; m["uns_ans"] += answered; continue
            m["ans"] += 1
            good = answered and bool(cited) and cited[0] in ok
            m["prim"] += good; m["forbid"] += bool(set(cited) & set(c["must_not"])); m["cites"] += len(cited) if answered else 0
            text = " ".join(e.corpus.sections[s].title + " " + e.corpus.sections[s].clean_text for s in cited if s in e.corpus.sections)
            # a number in the answer must occur in the cited text (section ids in brackets and list ordinals aside)
            body = re.sub(r"\([A-Z]+-\d+(?:\.\d+)?\)|[A-Za-z]+-\d+", "", r.answer_text) if answered else ""
            m["untrace"] += any(n not in text for n in NUM.findall(body))
            if c["kind"] == "personal":
                m["pers"] += 1; m["pers_ok"] += answered and "general schedule" in r.answer_text and not re.search(r"\b20\d\d-\d\d-\d\d\b", r.answer_text)
            if show and key == "ALL" and not good: print(f"FAIL[{c['cat']}/{c['lang']}] exp={c['primary']} got={cited} {r.stage} | {c['q']}")
            if show and key == "ALL" and set(cited) & set(c["must_not"]): print(f"FORBIDDEN {cited} | {c['q']}")
        if show and c["kind"] == "unsupported" and answered: print(f"UNSUP-ANSWERED {cited} | {c['q']}")
    return out

def table(out):
    print(f"{'set':14}{'n':>4}{'ans':>5}{'primary':>9}{'forbid':>8}{'cites/q':>9}{'untrace':>9}{'personal':>10}{'unsupAns':>10}")
    for k, m in out.items():
        a = m["ans"] or 1
        print(f"{k:14}{m['n']:>4}{m['ans']:>5}{m['prim']/a:>9.2f}{m['forbid']:>8}{m['cites']/a:>9.2f}{m['untrace']:>9}{m['pers_ok']:>6}/{m['pers']:<3}{m['uns_ans']:>6}/{m['uns']}")

if __name__ == "__main__":
    if "--off" in sys.argv: E.use_schedule = False
    table(evaluate(show="--show-failures" in sys.argv))
