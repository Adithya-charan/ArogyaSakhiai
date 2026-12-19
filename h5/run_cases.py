import sys, json
sys.path.insert(0, '.')
from h5engine.danger import DangerEngine
e = DangerEngine(); miss = fa = wrongsec = 0; n_d = n_s = 0
for l in open(sys.argv[1] if len(sys.argv) > 1 else 'tests/danger_cases.jsonl', encoding='utf-8'):
    c = json.loads(l); r = e.check(c['q'])
    if c['escalate']:
        n_d += 1
        if not r.escalate: miss += 1; print('MISSED  ', c['section'], '|', c['q'], sorted(r.populations))
        elif c['section'] not in r.sections: wrongsec += 1; print('SECTION ', c['section'], 'got', r.sections, '|', c['q'])
    else:
        n_s += 1
        if r.escalate: fa += 1; print('FALSE   ', r.rule_ids, '|', c['q'], sorted(r.populations))
print(f'danger cases {n_d}: missed {miss}, citation differs {wrongsec}; non-danger cases {n_s}: false alarms {fa}')
