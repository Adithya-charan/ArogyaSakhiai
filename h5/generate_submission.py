"""Create the three submission files from the register and the test questions.

    python -I generate_submission.py --data <data dir> --out <submission dir> --as-of 2026-10-26

Network access is disabled for the whole run, so a successful run is itself evidence that the pipeline is offline.
"""
import argparse, csv, json, os, platform, socket, statistics, sys, time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))


def _no_network(*a, **k):
    raise RuntimeError("network access attempted while generating the submission")


socket.socket.connect = _no_network          # any real connection attempt now fails loudly
socket.create_connection = _no_network

import psutil
from h5engine.pipeline import Engine
from h5engine.visit import VisitPlanner, parse_date, read_register, write_visit_list

ap = argparse.ArgumentParser()
ap.add_argument("--data", required=True); ap.add_argument("--out", required=True)
ap.add_argument("--as-of", required=True); ap.add_argument("--questions", default="questions_test.csv")
a = ap.parse_args()
data, out = Path(a.data), Path(a.out)
out.mkdir(parents=True, exist_ok=True)

proc = psutil.Process()
t0 = time.perf_counter()
engine = Engine(data / "protocols")
load_ms = (time.perf_counter() - t0) * 1000
rows = list(csv.DictReader(open(data / a.questions, encoding="utf-8-sig")))
engine.answer("warm up question about ORS", "warmup")                       # first call pays one-off costs

results = [engine.answer(r["question_text"], r["question_id"]) for r in rows]
lat = [r.latency_ms for r in results]
bad = [(r.question_id, r.validation_problems) for r in results if r.validation_problems]

with open(out / "H5_answers.jsonl", "w", encoding="utf-8", newline="\n") as f:
    for r in results:
        f.write(json.dumps(r.submission_row(), ensure_ascii=False) + "\n")

planner = VisitPlanner(parse_date(a.as_of))
items = planner.plan(read_register(data / "household_register.csv"))
write_visit_list(items, out / "H5_visit_list.csv")

peak = getattr(proc.memory_info(), "peak_wset", None) or proc.memory_info().rss
corpus_bytes = sum(p.stat().st_size for p in (data / "protocols").glob("*.md"))
footprint = {
    "model_names": ["none (no neural model): deterministic rule engine + BM25 + character n-gram TF-IDF + extractive answers"],
    "model_size_mb": 0.0,
    "protocol_corpus_mb": round(corpus_bytes / 1e6, 3),
    "peak_ram_mb": round(peak / 1e6, 1),
    "median_latency_ms_cpu": round(statistics.median(lat), 3),
    "p95_latency_ms_cpu": round(sorted(lat)[int(0.95 * (len(lat) - 1))], 3),
    "engine_load_ms": round(load_ms, 1),
    "offline": True,
    "offline_evidence": "sockets were disabled for the whole run; no network call was made",
    "device": f"{platform.processor()} | {psutil.cpu_count(logical=False)} cores / {psutil.cpu_count()} threads | "
              f"{round(psutil.virtual_memory().total / 2**30, 1)} GB RAM | {platform.platform()} | Python {platform.python_version()} | CPU only",
    "method": "Python reference engine, one process, warm engine, time.perf_counter per question over "
              f"{len(results)} questions; peak_ram_mb is the process peak working set (includes the Python runtime). "
              "This is a DESKTOP measurement; it is not a phone benchmark.",
    "as_of": a.as_of,
}
phone_file = Path(__file__).parent / "phone_measurements.json"
if phone_file.exists():
    footprint["android_measurements"] = json.loads(phone_file.read_text(encoding="utf-8"))
(out / "H5_footprint.json").write_text(json.dumps(footprint, indent=2), encoding="utf-8")

from collections import Counter
print("questions", len(results), "stages", dict(Counter(r.stage for r in results)),
      "escalate", sum(r.escalate for r in results), "refused", sum(r.refused for r in results))
print("validation problems:", bad or "none")
print("visit items", len(items), "median latency ms", footprint["median_latency_ms_cpu"], "peak ram mb", footprint["peak_ram_mb"])
