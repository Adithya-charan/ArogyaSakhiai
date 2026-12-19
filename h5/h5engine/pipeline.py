"""The central healthcare engine used by the submission generator, the tests and (through its Kotlin port) the app.

Order of work for one question:
    1. danger signs (deterministic)  -> refer immediately
    2. scope check (deterministic)   -> refuse and redirect
    3. retrieval and grounded answer -> cite at most two sections
No later step can undo an earlier step.
"""
from __future__ import annotations

import time
from dataclasses import dataclass, field
from pathlib import Path

from .answer import AnswerComposer, validate
from .danger import DangerEngine, DangerResult
from .protocols import Corpus, load_corpus
from .schedule import build_catalogue, lookup as schedule_lookup
from .retrieval import Retriever
from .scope import ScopeEngine


AGREE = 0.98
RUNNER_UP_RATIO = 0.5


@dataclass
class Result:
    question_id: str
    answer_text: str
    cited_section_ids: list[str]
    escalate: bool
    refused: bool
    latency_ms: float
    stage: str = ""                       # danger | scope | retrieval | nothing_found
    rule_ids: list[str] = field(default_factory=list)
    scores: list[tuple[str, float]] = field(default_factory=list)
    validation_problems: list[str] = field(default_factory=list)

    def submission_row(self) -> dict:
        return {"question_id": self.question_id, "answer_text": self.answer_text,
                "cited_section_ids": self.cited_section_ids, "escalate": self.escalate,
                "refused": self.refused, "latency_ms": round(self.latency_ms, 3)}


class Engine:
    def __init__(self, protocol_dir: str | Path | None = None, corpus: Corpus | None = None, embedder=None,
                 second_citation_ratio: float = 0.82, min_score: float = 0.12):
        self.corpus = corpus or load_corpus(protocol_dir)
        self.danger = DangerEngine()
        self.scope = ScopeEngine()
        self.retriever = Retriever(self.corpus, embedder=embedder)
        self.composer = AnswerComposer(self.corpus, self.retriever.bm)
        self.catalogue = build_catalogue(self.corpus)
        self.use_schedule = True
        self.second_ratio, self.min_score = second_citation_ratio, min_score

    def answer(self, question: str, question_id: str = "") -> Result:
        t0 = time.perf_counter()
        d: DangerResult = self.danger.check(question)
        if d.escalate:
            a = self.composer.for_escalation(question, d.sections, d.evidence)
            res = Result(question_id, a.text, a.cited, True, False, 0, "danger", d.rule_ids)
        else:
            sc = self.scope.check(question)
            if sc.refused:
                a = self.composer.for_refusal()
                res = Result(question_id, a.text, a.cited, False, True, 0, "scope", [sc.category])
            else:
                found = schedule_lookup(question, self.catalogue) if self.use_schedule else None
                hits = self.retriever.search(question, 3)
                if found is not None and not found.primary:
                    a = self.composer.for_nothing_found()
                    res = Result(question_id, a.text, a.cited, False, False, 0, "nothing_found", ["schedule:out_of_range"])
                elif found is not None:
                    # structured schedule record: the section that defines the schedule is the primary citation
                    res = Result(question_id, found.text, [found.primary] + found.supplementary, False, False, 0, "retrieval",
                                 ["schedule:" + ",".join(found.records)], scores=[(h.id, round(h.score, 3)) for h in hits])
                elif not hits or hits[0].score < self.min_score or not self.retriever.has_evidence(question):
                    a = self.composer.for_nothing_found()
                    res = Result(question_id, a.text, a.cited, False, False, 0, "nothing_found")
                else:
                    # both rankers (BM25 and character n-grams) put the same section first: it is always cited
                    agree = (hits[0].bm25 >= AGREE and hits[0].char >= AGREE)
                    # a runner-up far behind a section both rankers agree on is not a second source
                    keep = [h for h in hits if not agree or h.score >= RUNNER_UP_RATIO * hits[0].score]
                    a = self.composer.for_retrieval(question, [(h.id, h.score) for h in keep], reserve_first=agree)
                    res = Result(question_id, a.text, a.cited, False, False, 0, "retrieval",
                                 scores=[(h.id, round(h.score, 3)) for h in hits])
        v = validate(res.answer_text, res.cited_section_ids, self.corpus, question)
        res.validation_problems = v.problems
        res.latency_ms = (time.perf_counter() - t0) * 1000
        return res
