"""Python twin of core:h5-engine EvidenceVerifier: a generated answer is accepted only if the evidence supports it."""
import re

_NUM = re.compile(r"\d+(?:\.\d+)?"); _WORD = re.compile(r"[^\W\d_]{4,}", re.U); _TAG = re.compile(r"\((?:[A-Z]{2,4}-\d+(?:\.\d+)*)\)")


def verify(answer: str, cited: list[str], evidence: dict[str, str], leaf_ids: set[str], min_overlap: float = 0.6):
    problems = []
    if not cited: problems.append("no citation")
    if len(cited) > 2: problems.append("more than two citations")
    for c in cited:
        if c not in leaf_ids: problems.append(f"{c} not a leaf")
        if c not in evidence: problems.append(f"{c} not in retrieved evidence")
    support = " ".join(evidence[c] for c in cited if c in evidence).lower()
    sw = set(_WORD.findall(support))
    body = _TAG.sub(" ", answer)
    for n in set(_NUM.findall(body)):
        if not re.search(r"(?<![\d.])" + re.escape(n) + r"(?!\d)", support): problems.append(f"number {n} not in cited text")
    bad = []
    for sent in re.split(r"(?<=[.!?])\s+", body):
        sent = sent.strip()
        if len(sent) <= 12: continue
        ws = _WORD.findall(sent.lower())
        if ws and sum(1 for w in ws if w in sw or any(s.startswith(w[:5]) for s in sw)) / len(ws) < min_overlap: bad.append(sent)
    if bad: problems.append(f"{len(bad)} unsupported sentence(s)")
    return not problems, problems
