"""Official H5 regression check. Run it after every change that could touch the H5 workflow.

    python tools/h5_regression.py             compare against tools/h5_baseline.json (exit code 1 on regression)
    python tools/h5_regression.py --record    write the current results as the baseline

Everything is generated in a temporary folder; `submission/` and the organiser's files are only read.
Test-split answers are compared by count and hash only - question text is never printed.
"""
import argparse
import hashlib
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
H5 = ROOT / "h5"
OFFICIAL = ROOT / "h5_data" / "H5_Frontline_Health_Worker_Companion"
DATA = OFFICIAL / "data"
BASELINE = ROOT / "tools" / "h5_baseline.json"
AS_OF = "2026-10-26"
METRICS = ["primary_score", "escalation_gate", "escalation_recall", "false_escalation_rate", "refusal_accuracy",
           "citation_accuracy", "key_fact_coverage", "visit_list_f1", "visit_priority_accuracy"]
ANSWER_KEYS = {"question_id", "answer_text", "cited_section_ids", "escalate", "refused", "latency_ms"}


def run(args, cwd):
    p = subprocess.run([sys.executable, "-X", "utf8", *map(str, args)], cwd=cwd, capture_output=True, text=True,
                       encoding="utf-8")
    if p.returncode != 0:
        sys.exit(f"FAILED: {' '.join(map(str, args))}\n{p.stdout[-2000:]}\n{p.stderr[-4000:]}")
    return p.stdout


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def answers_without_latency(path: Path):
    rows = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip():
            r = json.loads(line)
            r.pop("latency_ms", None)
            rows[r["question_id"]] = sha(json.dumps(r, sort_keys=True, ensure_ascii=False).encode())
    return rows


def format_problems(path: Path, leaf_ids):
    bad = []
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        r = json.loads(line)
        if set(r) != ANSWER_KEYS:
            bad.append(f"line {n}: keys {sorted(r)}")
        if len(r["answer_text"]) > 400:
            bad.append(f"line {n}: answer over 400 characters")
        cites = r["cited_section_ids"]
        if len(cites) > 2 or any(c not in leaf_ids for c in cites):
            bad.append(f"line {n}: bad citations {cites}")
        if not r["refused"] and not cites:
            bad.append(f"line {n}: answered or escalated without a citation")
    return bad


def official_file_hashes():
    files = [OFFICIAL / "evaluate.py", *sorted(p for p in DATA.rglob("*") if p.is_file())]
    return {p.relative_to(OFFICIAL).as_posix(): sha(p.read_bytes()) for p in files}


def measure():
    sys.path.insert(0, str(H5))
    from h5engine.protocols import load_corpus
    corpus = load_corpus(str(DATA / "protocols"))
    sections = getattr(corpus, "sections", corpus)
    leaf_ids = {getattr(s, "id", s) for s in (sections.values() if isinstance(sections, dict) else sections)}
    with tempfile.TemporaryDirectory(prefix="h5reg-") as t:
        dev, full = Path(t) / "submission_dev", Path(t) / "submission"
        dev.mkdir()
        run(["make_dev_submission.py", dev], H5)
        run(["make_visit_list.py", "--register", DATA / "household_register.csv", "--as-of", AS_OF,
             "--out", dev / "H5_visit_list.csv"], H5)
        run(["evaluate.py", "--submission", dev, "--truth", "data/dev_truth.jsonl", "--out", Path(t) / "score.json"],
            OFFICIAL)
        score = json.loads((Path(t) / "score.json").read_text(encoding="utf-8"))
        run(["generate_submission.py", "--data", DATA, "--out", full, "--as-of", AS_OF], H5)
        test_rows = answers_without_latency(full / "H5_answers.jsonl")
        submitted = answers_without_latency(ROOT / "submission" / "H5_answers.jsonl")
        visit = (full / "H5_visit_list.csv").read_bytes().replace(b"\r\n", b"\n")
        return {
            "metrics": {k: score[k] for k in METRICS},
            "test_answer_count": len(test_rows),
            "test_answers_differing_from_submission": sum(test_rows.get(k) != v for k, v in submitted.items()),
            "visit_list_sha256": sha(visit),
            "format_problems": format_problems(full / "H5_answers.jsonl", leaf_ids)[:20],
            "official_files": official_file_hashes(),
        }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--record", action="store_true")
    now = measure()
    if ap.parse_args().record:
        BASELINE.write_text(json.dumps(now, indent=2) + "\n", encoding="utf-8")
        print(json.dumps({k: v for k, v in now.items() if k != "official_files"}, indent=2))
        print(f"baseline written to {BASELINE}")
        return
    base = json.loads(BASELINE.read_text(encoding="utf-8"))
    m, b = now["metrics"], base["metrics"]
    fails = []
    if m["escalation_recall"] < 1.0:
        fails.append(f"emergency recall {m['escalation_recall']} < 1.0")
    if m["false_escalation_rate"] > 0.20:
        fails.append(f"false escalation rate {m['false_escalation_rate']} > 0.20")
    for k in ["primary_score", "refusal_accuracy", "citation_accuracy", "key_fact_coverage", "visit_list_f1",
              "visit_priority_accuracy"]:
        if m[k] < b[k] - 1e-9:
            fails.append(f"{k} fell from {b[k]} to {m[k]}")
    if now["visit_list_sha256"] != base["visit_list_sha256"]:
        fails.append("official visit list changed")
    if now["format_problems"]:
        fails.append(f"submission format: {now['format_problems']}")
    if now["official_files"] != base["official_files"]:
        fails.append("an organiser-provided file was modified")
    for k in METRICS:
        print(f"  {k:<26} {b[k]!s:>10}  ->  {m[k]}")
    print(f"  test answers differing from submission/: {now['test_answers_differing_from_submission']} of {now['test_answer_count']}")
    if fails:
        print("REGRESSION:\n  - " + "\n  - ".join(fails))
        sys.exit(1)
    print("H5 REGRESSION CHECK: PASS")


if __name__ == "__main__":
    main()
