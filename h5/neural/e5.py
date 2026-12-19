"""multilingual-e5-small through ONNX Runtime (CPU). Mean pooling + L2 norm, "query: " / "passage: " prefixes added by the caller."""
from __future__ import annotations

import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer


class E5Embedder:
    def __init__(self, model_dir: str | Path, threads: int = 4, max_len: int = 512):
        d = Path(model_dir)
        self.tok = Tokenizer.from_file(str(d / "tokenizer.json"))
        self.tok.enable_truncation(max_length=max_len)
        self.tok.enable_padding(pad_id=1, pad_token="<pad>")
        so = ort.SessionOptions(); so.intra_op_num_threads = threads
        t0 = time.perf_counter()
        self.sess = ort.InferenceSession(str(d / "onnx" / "model.onnx"), so, providers=["CPUExecutionProvider"])
        self.load_ms = (time.perf_counter() - t0) * 1000
        self.inputs = {i.name for i in self.sess.get_inputs()}
        self.cache: dict[str, list[float]] = {}

    def encode(self, texts: list[str], batch: int = 8) -> list[list[float]]:
        out: list[list[float]] = []
        for t in texts:                                 # per-text cache: repeated queries are free
            if t in self.cache: continue
        todo = [t for t in dict.fromkeys(texts) if t not in self.cache]
        for i in range(0, len(todo), batch):
            part = todo[i:i + batch]
            enc = self.tok.encode_batch(part)
            ids = np.array([e.ids for e in enc], dtype=np.int64); mask = np.array([e.attention_mask for e in enc], dtype=np.int64)
            feed = {"input_ids": ids, "attention_mask": mask}
            if "token_type_ids" in self.inputs: feed["token_type_ids"] = np.zeros_like(ids)
            h = self.sess.run(None, feed)[0]
            m = mask[..., None].astype(np.float32)
            v = (h * m).sum(1) / m.sum(1).clip(min=1)
            v = v / np.linalg.norm(v, axis=1, keepdims=True).clip(min=1e-9)
            for t, row in zip(part, v): self.cache[t] = row.astype(np.float32).tolist()
        return [self.cache[t] for t in texts]
