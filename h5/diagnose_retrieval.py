"""python -X utf8 diagnose_retrieval.py "query" [expected,ids]   Prints how one question travels through the retriever and composer."""
import sys, re
sys.path.insert(0, '.')
from h5engine.pipeline import Engine
from h5engine.hinglish import expand, tokenize
from h5engine.retrieval import _weighted_query
from h5engine.answer import query_numbers
D = '../h5_data/H5_Frontline_Health_Worker_Companion/data/protocols'
e = Engine(D)

def language(q):
    if re.search(r'[\u0c00-\u0c7f]', q): return 'Telugu script'
    if re.search(r'[\u0900-\u097f]', q): return 'Hindi script'
    hin = len(re.findall(r'\b(?:kab|kitn\w*|hai|hain|ka|ki|ke|me|mein|pe|kaise|dena|lagta|hafte|mahine|bachch\w*|tike|tika|dawai|karen|karna)\b', q.lower()))
    return 'Hinglish/code-mixed' if hin else 'English'

def show(q, expected=()):
    r = e.retriever; w = _weighted_query(q, r.exp_weight)
    print('='*100); print('QUERY      :', q); print('LANGUAGE   :', language(q))
    print('NORMALISED :', ' '.join(expand(q))); print('QUERY WORDS:', {k: round(v, 2) for k, v in w.items()})
    print('NUMBERS    :', query_numbers(q))
    b = r.bm.score(w); c = r.ch.score(' '.join(expand(q)))
    nb = r._norm(b); nc = r._norm(c)
    print('BM25 top   :', [(i, round(nb[i], 2)) for i in sorted(nb, key=nb.get, reverse=True)[:5]])
    print('CHAR top   :', [(i, round(nc[i], 2)) for i in sorted(nc, key=nc.get, reverse=True)[:5]])
    hits = r.search(q, 5)
    print('COMBINED   :', [(h.id, round(h.score, 2), round(h.bm25, 2), round(h.char, 2)) for h in hits])
    res = e.answer(q)
    print('STAGE      :', res.stage, '| CITED:', res.cited_section_ids, '| EXPECTED:', list(expected))
    print('ANSWER     :', res.answer_text)

if __name__ == '__main__':
    show(sys.argv[1], sys.argv[2].split(',') if len(sys.argv) > 2 else ())
