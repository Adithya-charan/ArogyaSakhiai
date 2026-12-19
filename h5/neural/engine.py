"""Neural variant of the engine. Danger and scope steps are inherited unchanged (deterministic, run first, never overridable).
Only the retrieval stage differs: e5 adds semantic similarity, and Qwen may phrase the answer. Anything that fails verification falls back
to the existing extractive answer, so this class can never be worse than the lexical engine on safety."""
from __future__ import annotations
import time
from h5engine.answer import validate
from h5engine.pipeline import Engine, Result
from .verify import verify


class NeuralEngine(Engine):
    def __init__(self, protocol_dir, embedder=None, generator=None, w_dense: float = 3.0, **kw):
        super().__init__(protocol_dir, embedder=embedder, **kw)
        if embedder is not None: self.retriever.w = (1.0, 0.4, w_dense)
        self.generator = generator
        self.leaf = set(self.corpus.sections)
        self.stats = {"generated": 0, "accepted": 0, "fallback": 0, "not_in_book": 0}

    def answer(self, question: str, question_id: str = "") -> Result:
        res = super().answer(question, question_id)
        if self.generator is None or res.stage != "retrieval": return res
        t0 = time.perf_counter()
        top = [sid for sid, _ in res.scores[:2]]
        ev = {sid: self.corpus.sections[sid].clean_text for sid in top}
        self.stats["generated"] += 1
        text = self.generator.generate(question, [(s, ev[s]) for s in top])
        if text.startswith("NOT_IN_BOOK") or not text:
            self.stats["not_in_book"] += 1; self.stats["fallback"] += 1; return res
        # cite only sections whose text supports the generated sentence(s)
        cited = [s for s in top if verify(text, [s], ev, self.leaf)[0]] or []
        if not cited:
            ok, _ = verify(text, top, ev, self.leaf)
            cited = top if ok else []
        if not cited: self.stats["fallback"] += 1; return res
        final = f"{text} " + " ".join(f"({c})" for c in cited)
        ok, _ = verify(final, cited, ev, self.leaf); v = validate(final, cited, self.corpus, question)
        if not ok or not v.ok or len(final) > 400: self.stats["fallback"] += 1; return res
        self.stats["accepted"] += 1
        return Result(res.question_id, final, cited, False, False, res.latency_ms + (time.perf_counter() - t0) * 1000, "retrieval_neural", scores=res.scores)
