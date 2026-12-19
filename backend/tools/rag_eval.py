"""Compare answer pipelines on the OFFICIAL DEV set (never the test set) with the official scorer, plus latency.

  A  extractive baseline (the shipped engine)
  B  generative, no validation   (what the model said, raw)
  C  generative + validation, falling back to extractive on any failed check  (what the hub serves)
  D  fallback only (model switched off)  == A by construction, reported for completeness

Run from backend/:  python -m tools.rag_eval [--out DIR]
"""
from __future__ import annotations

import argparse
import csv
import json
import statistics
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
H5 = ROOT / "h5_data" / "H5_Frontline_Health_Worker_Companion"
sys.path.insert(0, str(ROOT / "backend"))
from app.services import rag  # noqa: E402


def main() -> None:
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default=str(ROOT / "h5" / "rag" / "out" / "hub_rag_eval")); ap.add_argument("--limit", type=int, default=0)
    a = ap.parse_args(); out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    rows = list(csv.DictReader(open(H5 / "data" / "questions_dev.csv", encoding="utf-8-sig")))
    if a.limit: rows = rows[: a.limit]
    eng = rag.get_engine()
    runs: dict[str, list[dict]] = {"A_extractive": [], "B_generative_raw": [], "C_generative_validated": []}
    lat: dict[str, list[float]] = {k: [] for k in runs}; modes = {"GENERATIVE": 0, "EXTRACTIVE_FALLBACK": 0, "EXTRACTIVE": 0}; reasons: dict[str, int] = {}
    import urllib.request
    rag.ollama_generate("warm up")  # load the model once so latency below is steady-state; load time is reported separately
    for r in rows:
        q, qid = r["question_text"], r["question_id"]
        base = eng.answer(q, qid); runs["A_extractive"].append(base.submission_row()); lat["A_extractive"].append(base.latency_ms)
        t = time.perf_counter(); res = rag.answer(q); dt = (time.perf_counter() - t) * 1000
        modes[res.mode] += 1
        for p in res.problems: reasons[p.split(" (")[0].split(":")[0][:40]] = reasons.get(p.split(" (")[0].split(":")[0][:40], 0) + 1
        c = {**base.submission_row(), "answer_text": res.text, "cited_section_ids": res.cited}
        runs["C_generative_validated"].append(c); lat["C_generative_validated"].append(dt)
        raw = res.draft if res.draft is not None else (res.text if res.mode == "GENERATIVE" else base.answer_text)
        b = {**base.submission_row(), "answer_text": raw}
        if res.mode == "EXTRACTIVE_FALLBACK" and res.draft is not None: b["cited_section_ids"] = base.cited_section_ids
        runs["B_generative_raw"].append(b); lat["B_generative_raw"].append(dt)
    summary: dict = {"questions": len(rows), "model": rag.get_settings().rag_model, "modes": modes, "rejection_reasons": reasons, "systems": {}}
    for name, items in runs.items():
        d = out / name; d.mkdir(exist_ok=True)
        with open(d / "H5_answers.jsonl", "w", encoding="utf-8", newline="\n") as f:
            for it in items: f.write(json.dumps(it, ensure_ascii=False) + "\n")
        vis = ROOT / "submission" / "H5_visit_list.csv"
        if vis.exists(): (d / "H5_visit_list.csv").write_bytes(vis.read_bytes())
        sc = d / "score.json"
        subprocess.run([sys.executable, "-X", "utf8", str(H5 / "evaluate.py"), "--submission", str(d), "--truth", str(H5 / "data" / "dev_truth.jsonl"), "--out", str(sc)], capture_output=True)
        score = json.loads(sc.read_text(encoding="utf-8")) if sc.exists() else {}
        l = sorted(lat[name])
        summary["systems"][name] = {"score": score, "latency_ms": {"median": round(statistics.median(l), 1), "p95": round(l[int(0.95 * (len(l) - 1))], 1), "max": round(l[-1], 1)}}
    summary["systems"]["D_fallback_only"] = {"note": "identical to A_extractive by construction (generation switched off)"}
    (out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({k: v for k, v in summary.items() if k != "systems"}, indent=1)); 
    for n, v in summary["systems"].items(): print(n, json.dumps(v.get("score", {}) and {k: v["score"].get(k) for k in list(v["score"])[:14]}, ensure_ascii=False)[:600], v.get("latency_ms"))


if __name__ == "__main__":
    main()
