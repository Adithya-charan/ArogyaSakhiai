"""python make_dev_submission_neural.py <out dir> <lexical|e5|e5+qwen> [questions csv]"""
import sys, csv, json, time
sys.path.insert(0, '.')
from pathlib import Path
from neural.engine import NeuralEngine
from neural.e5 import E5Embedder
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/'
out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True); mode = sys.argv[2]
q = sys.argv[3] if len(sys.argv) > 3 else D + 'questions_dev.csv'
emb = E5Embedder('../models/neural/e5') if 'e5' in mode else None
gen = None
if 'qwen' in mode:
    from neural.qwen import QwenGenerator; gen = QwenGenerator('../models/neural/qwen/qwen2.5-0.5b-instruct-q4_k_m.gguf')
e = NeuralEngine(D + 'protocols', embedder=emb, generator=gen)
rows = list(csv.DictReader(open(q, encoding='utf-8-sig'))); lat = []
with open(out / 'H5_answers.jsonl', 'w', encoding='utf-8', newline='\n') as f:
    for r in rows:
        t = time.perf_counter(); res = e.answer(r['question_text'], r['question_id']); lat.append((time.perf_counter() - t) * 1000)
        f.write(json.dumps(res.submission_row(), ensure_ascii=False) + '\n')
lat.sort(); import psutil, json as _j
pk = psutil.Process().memory_info().peak_wset / 1e6
print('FOOTPRINT', _j.dumps({'mode': mode, 'peak_ram_mb': round(pk, 1), 'e5_load_ms': round(emb.load_ms) if emb else None, 'qwen_load_ms': round(gen.load_ms) if gen else None}))
print(mode, 'questions', len(rows), 'median ms', round(lat[len(lat)//2], 1), 'p95 ms', round(lat[int(len(lat)*.95)], 1), 'stats', e.stats)
