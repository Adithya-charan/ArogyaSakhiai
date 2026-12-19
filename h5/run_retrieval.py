import sys, csv, json
sys.path.insert(0, '.')
from h5engine.protocols import load_corpus
from h5engine.retrieval import Retriever
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/'
c = load_corpus(D + 'protocols'); r = Retriever(c)
def evaluate(rows, show=False):
    n = t1 = t2 = t3 = 0
    for q, exp in rows:
        hits = [h.id for h in r.search(q, 3)]; n += 1
        t1 += hits[0] in exp; t2 += bool(set(hits[:2]) & set(exp)); t3 += bool(set(hits) & set(exp))
        if show and not set(hits[:2]) & set(exp): print('  MISS', exp, hits, '|', q[:80])
    return n, t1, t2, t3
dev = []
qs = {x['question_id']: x['question_text'] for x in csv.DictReader(open(D + 'questions_dev.csv', encoding='utf-8-sig'))}
for l in open(D + 'dev_truth.jsonl', encoding='utf-8'):
    t = json.loads(l)
    if not t['out_of_scope'] and not t['must_escalate']: dev.append((qs[t['question_id']], t['expected_section_ids']))
own = [json.loads(l) for l in open('tests/retrieval_cases.jsonl', encoding='utf-8')]
for name, rows in (('dev', dev), ('own tune', [(o['q'], o['expected']) for o in own if o['split'] == 'tune']), ('own heldout', [(o['q'], o['expected']) for o in own if o['split'] == 'heldout'])):
    n, a, b, cc = evaluate(rows, show='-v' in sys.argv)
    print(f'{name:12} n={n:3} top1 {a/n:.2f} top2 {b/n:.2f} top3 {cc/n:.2f}')
