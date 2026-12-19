"""Qwen2.5-0.5B-Instruct (GGUF, Q4_K_M) through llama.cpp. It only rewrites protocol evidence into a short answer; it never decides escalation or scope."""
from __future__ import annotations
import re, time
from pathlib import Path

SYSTEM = ("You help an ASHA health worker. Answer ONLY with facts written in the PROTOCOL TEXT below. Copy numbers, ages, doses and durations exactly as written. "
          "Do not diagnose, do not prescribe, do not add any advice that is not in the text. Use at most 3 short sentences and under 330 characters. "
          "If the text does not answer the question, reply exactly: NOT_IN_BOOK")


class QwenGenerator:
    def __init__(self, path: str | Path, threads: int = 4, n_ctx: int = 2048):
        from llama_cpp import Llama
        t0 = time.perf_counter()
        self.llm = Llama(model_path=str(path), n_ctx=n_ctx, n_threads=threads, verbose=False, seed=1)
        self.load_ms = (time.perf_counter() - t0) * 1000

    def generate(self, question: str, evidence: list[tuple[str, str]], max_tokens: int = 110) -> str:
        ctx = "\n\n".join(f"[{sid}] {txt[:900]}" for sid, txt in evidence)
        msgs = [{"role": "system", "content": SYSTEM}, {"role": "user", "content": f"PROTOCOL TEXT:\n{ctx}\n\nQUESTION: {question}\n\nANSWER:"}]
        out = self.llm.create_chat_completion(messages=msgs, temperature=0.0, max_tokens=max_tokens)
        return re.sub(r"\s+", " ", out["choices"][0]["message"]["content"]).strip()
