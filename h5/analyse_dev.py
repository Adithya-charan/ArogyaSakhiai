import sys, csv, json, importlib.util
sys.path.insert(0, '.')
spec = importlib.util.spec_from_file_location('ev', '../h5_data/H5_Frontline_Health_Worker_Companion/evaluate.py'); ev = importlib.util.module_from_spec(spec); spec.loader.exec_module(ev)
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/'
from h5engine.pipeline import Engine
e = Engine(D + 'protocols')
qs = {x['question_id']: x['question_text'] for x in csv.DictReader(open(D + 'questions_dev.csv', encoding='utf-8-sig'))}
for l in open(D + 'dev_truth.jsonl', encoding='utf-8'):
    t = json.loads(l)
    if t['out_of_scope']: continue
    r = e.answer(qs[t['question_id']], t['question_id'])
    facts = t['key_fact_alternatives'] or [[f] for f in t['key_facts']]
    text = r.answer_text[:400]
    miss = [a[0] for a in facts if not any(ev.fact_in_text(x, text) for x in a)]
    cit_ok = any(c.upper() in {x.upper() for x in t['expected_section_ids']} for c in r.cited_section_ids)
    if miss or not cit_ok:
        print(t['question_id'], t['category'], 'CITE_OK' if cit_ok else 'CITE_BAD', 'expected', t['expected_section_ids'], 'cited', r.cited_section_ids, r.stage)
        print('   Q:', qs[t['question_id']][:110]); print('   missing facts:', miss); print('   A:', r.answer_text[:260])
