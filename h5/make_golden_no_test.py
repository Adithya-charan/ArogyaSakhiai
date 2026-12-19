"""Like make_golden.py but never reads the official test questions: golden = own cases + adversarial cases, full = dev + own + adversarial."""
import csv, json, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parent; sys.path.insert(0, str(ROOT))
from h5engine.pipeline import Engine
data, out = Path(sys.argv[1]), Path(sys.argv[2])
e = Engine(data / "protocols"); here = ROOT / "tests"
dev = [r["question_text"] for r in csv.DictReader(open(data / "questions_dev.csv", encoding="utf-8-sig"))]
src = open(ROOT / "make_golden.py", encoding="utf-8").read()
import re
files = re.findall(r'"([a-z_0-9]+\.jsonl)"', src.split("own = ")[1].split("\n\n")[0])
own = [json.loads(l)["q"] for f in files for l in open(here / f, encoding="utf-8")]
own += [json.loads(l)["q"] for l in open(here / "retrieval_schedule_cases.jsonl", encoding="utf-8")]
own += [json.loads(l)["q"] for l in open(here / "independent_eval_cases.jsonl", encoding="utf-8") if l.strip()]
import os
if os.path.exists(here / "independent_eval_v2_cases.jsonl"):
    own += [json.loads(l)["q"] for l in open(here / "independent_eval_v2_cases.jsonl", encoding="utf-8") if l.strip()]
adv = [json.loads(l)["q"] for l in open(here / "adversarial_cases.jsonl", encoding="utf-8")]
def gold(qs):
    rows = []
    for q in qs:
        r = e.answer(q); rows.append(dict(q=q, escalate=r.escalate, refused=r.refused, stage=r.stage, cited=r.cited_section_ids, answer=r.answer_text, rules=r.rule_ids))
    return rows
out.mkdir(parents=True, exist_ok=True)
(out / "golden_answers.json").write_text(json.dumps(gold(own + adv), ensure_ascii=False), encoding="utf-8")
(out / "golden_answers_full.json").write_text(json.dumps(gold(dev + own + adv), ensure_ascii=False), encoding="utf-8")
print("golden", len(own + adv), "full", len(dev + own + adv), "files", files)
