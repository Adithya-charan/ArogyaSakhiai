"""Golden outputs of the Python engine, used by the Kotlin parity tests.

    python -I make_golden.py <data dir> <output dir>

Writes golden_answers.json (our own authored cases only; safe to publish) and golden_answers_full.json,
which also contains the official test questions and must stay out of the repository and the ZIP.
"""
import csv, json, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from h5engine.pipeline import Engine

data, out = Path(sys.argv[1]), Path(sys.argv[2])
e = Engine(data / "protocols")
here = Path(__file__).parent / "tests"
dev = [r["question_text"] for r in csv.DictReader(open(data / "questions_dev.csv", encoding="utf-8-sig"))]
test = [r["question_text"] for r in csv.DictReader(open(data / "questions_test.csv", encoding="utf-8-sig"))]
own = [json.loads(l)["q"] for f in ("danger_cases.jsonl", "danger_heldout_v1.jsonl", "danger_heldout_v3.jsonl", "danger_heldout_v4.jsonl", "danger_heldout_v5.jsonl", "danger_heldout_v6.jsonl", "scope_cases.jsonl", "retrieval_cases.jsonl")
       for l in open(here / f, encoding="utf-8")]


def gold(qs):
    rows = []
    for q in qs:
        r = e.answer(q)
        rows.append(dict(q=q, escalate=r.escalate, refused=r.refused, stage=r.stage, cited=r.cited_section_ids, answer=r.answer_text, rules=r.rule_ids))
    return rows


out.mkdir(parents=True, exist_ok=True)
(out / "golden_answers.json").write_text(json.dumps(gold(own), ensure_ascii=False), encoding="utf-8")
(out / "golden_answers_full.json").write_text(json.dumps(gold(dev + test + own), ensure_ascii=False), encoding="utf-8")
print("golden", len(own), "and full", len(dev + test + own))
