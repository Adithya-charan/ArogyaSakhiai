"""Lexical vs lexical+e5 retrieval. Weight is chosen on our own TUNE cases only, then reported on heldout + official dev."""
import sys, csv, json, time
sys.path.insert(0, '.')
from h5engine.protocols import load_corpus
from h5engine.retrieval import Retriever
from neural.e5 import E5Embedder
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/'
M = '../models/neural/e5'
c = load_corpus(D + 'protocols')
emb = E5Embedder(M); t0 = time.perf_counter()
r0 = Retriever(c)
r1 = Retriever(c, embedder=emb)
print(f'e5 load {emb.load_ms:.0f} ms; embedding 107 sections {1000*(time.perf_counter()-t0):.0f} ms')
qs = {x['question_id']: x['question_text'] for x in csv.DictReader(open(D + 'questions_dev.csv', encoding='utf-8-sig'))}
dev = []
for l in open(D + 'dev_truth.jsonl', encoding='utf-8'):
    t = json.loads(l)
    if not t['out_of_scope'] and not t['must_escalate']: dev.append((qs[t['question_id']], t['expected_section_ids']))
own = [json.loads(l) for l in open('tests/retrieval_cases.jsonl', encoding='utf-8')]
sets = {'own tune': [(o['q'], o['expected']) for o in own if o['split'] == 'tune'], 'own heldout': [(o['q'], o['expected']) for o in own if o['split'] == 'heldout'], 'dev': dev}
def score(r, rows, w=None):
    if w is not None: r.w = (1.0, 0.4, w)
    n = t1 = t2 = 0
    for q, exp in rows:
        h = [x.id for x in r.search(q, 3)]; n += 1; t1 += h[0] in exp; t2 += bool(set(h[:2]) & set(exp))
    return t1 / n, t2 / n
print('lexical only:', {k: tuple(round(x, 2) for x in score(r0, v)) for k, v in sets.items()})
best = None
for w in (0.0, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0):
    res = {k: score(r1, v, w) for k, v in sets.items()}
    print(f'w_dense={w:<4}', {k: tuple(round(x, 2) for x in v) for k, v in res.items()})
    key = (res['own tune'][1], res['own tune'][0])
    if best is None or key > best[0]: best = (key, w)
print('chosen on tune only:', best[1])
