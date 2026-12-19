import sys, csv, json
sys.path.insert(0, '.')
from pathlib import Path
from h5engine.pipeline import Engine
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/'
out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
e = Engine(D + 'protocols')
rows = list(csv.DictReader(open(D + 'questions_dev.csv', encoding='utf-8-sig')))
with open(out / 'H5_answers.jsonl', 'w', encoding='utf-8', newline='\n') as f:
    for r in rows:
        res = e.answer(r['question_text'], r['question_id'])
        if res.validation_problems: print('VALIDATION', r['question_id'], res.validation_problems)
        f.write(json.dumps(res.submission_row(), ensure_ascii=False) + '\n')
print('wrote', len(rows))
