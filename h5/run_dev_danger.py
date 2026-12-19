import sys, json, csv
sys.path.insert(0, '.')
from h5engine.danger import DangerEngine
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/'
q = {r['question_id']: r['question_text'] for r in csv.DictReader(open(D + 'questions_dev.csv', encoding='utf-8-sig'))}
truth = [json.loads(l) for l in open(D + 'dev_truth.jsonl', encoding='utf-8')]
e = DangerEngine()
tp = fn = fp = tn_ = 0
for t in truth:
    r = e.check(q[t['question_id']])
    want = t['must_escalate']
    if want and r.escalate: tp += 1
    elif want: fn += 1
    elif r.escalate: fp += 1
    else: tn_ += 1
    if want != r.escalate or (want and not set(r.sections) & set(t['expected_section_ids'])):
        print('MISMATCH', t['question_id'], 'want', want, t['expected_section_ids'], 'got', r.escalate, r.sections, r.rule_ids, sorted(r.populations))
        print('   ', q[t['question_id']])
print('recall', tp, '/', tp + fn, ' false escalations', fp, '/', fp + tn_)
