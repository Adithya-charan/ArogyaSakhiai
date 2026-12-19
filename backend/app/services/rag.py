"""Local generative RAG for the ANM hub.

Order of work (a later step can never undo an earlier one):
  1. the deterministic H5 engine decides emergency / out-of-scope / nothing-found; the language model is never consulted for these
  2. for an ordinary protocol question the engine's retrieval picks the sections (at most two) and writes its extractive answer
  3. a local model (Ollama) may rephrase that evidence into a short answer, using ONLY those sections
  4. the draft is validated (real citations, every number from the cited text, length, no unsupported wording)
  5. if the model is unavailable, slow, or the draft fails validation, the extractive answer is returned instead
"""
from __future__ import annotations

import json
import re
import sys
import threading
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from typing import Any

from app.core.config import get_settings

MAX_CHARS = 400
_lock = threading.Lock()
_engine: Any = None


def get_engine():
    """The H5 engine (BM25 + character n-gram retrieval, danger and scope rules), loaded once."""
    global _engine
    with _lock:
        if _engine is None:
            s = get_settings()
            if s.h5_dir not in sys.path:
                sys.path.insert(0, s.h5_dir)
            from h5engine.pipeline import Engine  # noqa: PLC0415
            _engine = Engine(s.protocol_dir)
        return _engine


@dataclass
class RagAnswer:
    text: str
    cited: list[str]
    mode: str                    # EXTRACTIVE | GENERATIVE | EXTRACTIVE_FALLBACK
    stage: str                   # danger | scope | retrieval | nothing_found
    escalate: bool
    refused: bool
    latency_ms: float
    problems: list[str] = field(default_factory=list)   # why a generated draft was rejected
    model: str | None = None
    draft: str | None = None                            # the rejected draft, for evaluation only; never sent to a phone

    def public(self) -> dict:
        label = {"GENERATIVE": "Hub AI answer (local model, checked against the protocol)", "EXTRACTIVE_FALLBACK": "Hub protocol answer (AI draft rejected by checks)",
                 "EXTRACTIVE": "Hub protocol answer"}[self.mode]
        return {"answer": self.text, "cited_section_ids": self.cited, "mode": self.mode, "source_label": label, "emergency": self.escalate,
                "refused": self.refused, "latency_ms": round(self.latency_ms)}


SYSTEM = ("You help an ASHA community health worker. Answer ONLY from the EVIDENCE sections. Rules: "
          "1) Use at most 3 short sentences and under 380 characters in total. "
          "2) Every number, dose, day or week you write must appear in the evidence. Do not add medicines, doses or advice that are not in the evidence. "
          "3) Cite the section id in brackets, like (ANC-1.2), for what you state. "
          "4) Reply in the same language as the QUESTION. "
          "5) If the evidence does not answer the question, say so briefly. Do not diagnose.")


def build_prompt(question: str, sections: list[tuple[str, str, str]]) -> str:
    ev = "\n\n".join(f"[{sid}] {title}\n{text}" for sid, title, text in sections)
    return f"EVIDENCE:\n{ev}\n\nQUESTION: {question}\n\nANSWER:"


_SCHEMA = {"type": "object", "properties": {"answer": {"type": "string", "maxLength": 380}}, "required": ["answer"]}


def ollama_generate(prompt: str, *, system: str = SYSTEM, timeout: float | None = None) -> str:
    """One constrained call. qwen3 is a reasoning model and prints its reasoning if allowed; a JSON schema makes it write only the answer."""
    s = get_settings()
    body = {"model": s.rag_model, "stream": False, "think": False, "format": _SCHEMA, "keep_alive": "10m",
            "options": {"temperature": 0, "num_predict": 260, "num_ctx": 4096},
            "messages": [{"role": "system", "content": system + ' Reply with JSON only: {"answer": "..."}. Write the final answer directly, no reasoning.'},
                         {"role": "user", "content": prompt}]}
    req = urllib.request.Request(s.ollama_url.rstrip("/") + "/api/chat", data=json.dumps(body).encode(), headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout or s.rag_timeout_seconds) as r:  # noqa: S310  (local Ollama URL from settings)
        raw = json.load(r)["message"]["content"]
    return str(json.loads(raw).get("answer", "")).strip()


def ollama_available() -> bool:
    try:
        urllib.request.urlopen(get_settings().ollama_url.rstrip("/") + "/api/tags", timeout=2).read()
        return True
    except (urllib.error.URLError, OSError, ValueError):
        return False


_WORD = re.compile(r"[^\W\d_]{5,}", re.U)


def check_draft(draft: str, provided: list[str], corpus, question: str) -> list[str]:
    """Reasons to reject a model draft. Empty list = acceptable."""
    from h5engine.answer import validate  # noqa: PLC0415
    problems: list[str] = []
    if not draft.strip():
        return ["empty"]
    if len(draft) > MAX_CHARS:
        problems.append("longer than the limit")
    mentioned = re.findall(r"\b[A-Z]{2,4}-\d+\.\d+\b", draft)
    if not mentioned:
        problems.append("no section cited")
    bad = [m for m in mentioned if m not in provided]
    if bad:
        problems.append("cites sections it was not given: " + ",".join(bad))
    v = validate(draft, [m for m in mentioned if m in provided][:2] or provided[:2], corpus, question)
    problems += v.problems
    # wording support: most longer words must come from the evidence or the question (the model may not bring in new clinical content)
    src = (question + " " + " ".join(corpus[c].title + " " + corpus[c].clean_text for c in provided if c in corpus)).lower()
    stripped = re.sub(r"\b[A-Z]{2,4}-\d+\.\d+\b", " ", draft)
    words = [w.lower() for w in _WORD.findall(stripped)]
    if words:
        unsupported = [w for w in words if w[:5] not in src]
        if len(unsupported) / len(words) > 0.3:
            problems.append(f"unsupported wording ({len(unsupported)}/{len(words)} words not in the evidence)")
    if re.search(r"\b(?:\+?\d[\d \-]{7,}\d)\b", draft):
        problems.append("contains a phone number")
    return problems


def answer(question: str, *, generate: bool = True, generator=None) -> RagAnswer:
    """`generator(prompt) -> str` can be replaced in tests and evaluations (default: local Ollama)."""
    t0 = time.perf_counter()
    eng = get_engine()
    base = eng.answer(question)
    ms = lambda: (time.perf_counter() - t0) * 1000   # noqa: E731
    if base.stage != "retrieval" or base.escalate or base.refused or not base.cited_section_ids or not generate:
        return RagAnswer(base.answer_text, base.cited_section_ids, "EXTRACTIVE", base.stage, base.escalate, base.refused, ms())
    provided = list(base.cited_section_ids)
    secs = [(c, eng.corpus[c].title, eng.corpus[c].clean_text) for c in provided]
    gen = generator or ollama_generate
    try:
        draft = gen(build_prompt(question, secs))
    except Exception as exc:  # noqa: BLE001 - any model failure falls back to the checked extractive answer
        return RagAnswer(base.answer_text, provided, "EXTRACTIVE_FALLBACK", base.stage, False, False, ms(), [f"model unavailable: {type(exc).__name__}"])
    problems = check_draft(draft, provided, eng.corpus, question)
    if problems:
        return RagAnswer(base.answer_text, provided, "EXTRACTIVE_FALLBACK", base.stage, False, False, ms(), problems, get_settings().rag_model, draft)
    # the answer is grounded on exactly the sections the retriever chose and the model was given (the draft must cite at least one of them)
    return RagAnswer(draft.strip(), provided[:2], "GENERATIVE", base.stage, False, False, ms(), [], get_settings().rag_model)
