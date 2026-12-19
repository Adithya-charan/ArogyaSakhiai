"""Hybrid retrieval over protocol leaf sections: BM25 (exact terms) + character n-gram TF-IDF (spelling variants)
+ an optional dense embedder for semantic similarity. No network, no GPU.
"""
from __future__ import annotations

import math
import re
from collections import Counter
from dataclasses import dataclass

from .hinglish import doc_aliases, expand, tokenize
from .protocols import Corpus
from .qu import section_topics, topics_of, doc_ordinals, ordinal_positions, ordinal_token, ORDINALS
from .textnorm import fold

STOP = set("a an the of in on at to for is are was were be been it this that and or if as by with from do does did you your i we they he she "
           "hai hain ho hoga hogi ka ki ke ko me mein se par pe aur ya to bhi nahi na kya kab kaise kitna kitne kitni hum mai main "
           "ek koi kuch sab uska uski uske unka unki unke iska iski iske yeh ye woh wo toh hi tha thi the raha rahi rahe karna kare "
           "karte karein karen hota hoti hote didi ji sir madam meri mera mere ab abhi tak liye wala wali wale kar kal aaj "
           "namaste baat poochni thi anm phone utha rahi bol hu bahut thoda".split())


def _words(text: str) -> list[str]:
    return [w for w in expand(text) if w not in STOP and len(w) > 0]


def _is_number_word(text: str, w: str) -> bool:
    """True when this ordinal word in the question really means a number (not 'third trimester')."""
    from .qu import _WORD, NOT_NUMBER_AFTER
    from .textnorm import fold
    toks = _WORD.findall(fold(text))
    return any(t == w and (i + 1 >= len(toks) or toks[i + 1] not in NOT_NUMBER_AFTER) for i, t in enumerate(toks))


CODE_WEIGHT = 1.6
ORD_WEIGHT = 0.3


def _weighted_query(text: str, exp_weight: float) -> dict[str, float]:
    """Words the worker typed count fully; English words added by the Hinglish map count less."""
    ords = ordinal_positions(text)
    typed = [w for w in tokenize(text) if w not in STOP and not (w in ORDINALS and _is_number_word(text, w))]
    q: dict[str, float] = {}
    for w in typed:
        q[w] = max(q.get(w, 0.0), 1.0)
    for w in _words(text):
        if w not in q and not (w in ORDINALS and _is_number_word(text, w)):
            q[w] = exp_weight
    for _, n in ords:
        q[ordinal_token(n)] = ORD_WEIGHT
        for w in dict.fromkeys(typed + _words(text)):   # dose / visit codes: "second dose of penta" -> penta-2
            if w not in ORDINALS and len(w) > 1 and not w.isdigit():
                q[f"{w}-{n}"] = CODE_WEIGHT
    return q


class BM25:
    def __init__(self, docs: dict[str, list[str]], k1: float = 1.4, b: float = 0.7, idf_power: float = 1.0):
        self.idf_power = idf_power
        self.ids = list(docs)
        self.tf = {i: Counter(t) for i, t in docs.items()}
        self.len = {i: len(t) for i, t in docs.items()}
        self.avg = sum(self.len.values()) / max(1, len(self.len))
        self.df: Counter = Counter()
        for c in self.tf.values():
            self.df.update(c.keys())
        self.n, self.k1, self.b = len(self.ids), k1, b

    def idf(self, term: str) -> float:
        df = self.df.get(term, 0)
        return math.log(1 + (self.n - df + 0.5) / (df + 0.5)) ** self.idf_power

    def score(self, query: "dict[str, float]") -> dict[str, float]:
        out: dict[str, float] = {}
        q = query
        for i in self.ids:
            tf, dl, s = self.tf[i], self.len[i], 0.0
            for t, qc in q.items():
                f = tf.get(t)
                if f:
                    s += self.idf(t) * f * (self.k1 + 1) / (f + self.k1 * (1 - self.b + self.b * dl / self.avg)) * qc
            out[i] = s
        return out


def _ngrams(text: str, lo: int = 3, hi: int = 5) -> Counter:
    c: Counter = Counter()
    for w in tokenize(text):
        if w in STOP:
            continue
        p = f" {w} "
        for n in range(lo, hi + 1):
            for k in range(len(p) - n + 1):
                c[p[k:k + n]] += 1
    return c


class CharTfidf:
    def __init__(self, docs: dict[str, str]):
        self.vec = {i: _ngrams(t) for i, t in docs.items()}
        df: Counter = Counter()
        for v in self.vec.values():
            df.update(v.keys())
        n = len(self.vec)
        self.idf = {g: math.log((1 + n) / (1 + d)) + 1 for g, d in df.items()}
        self.w = {i: self._weigh(v) for i, v in self.vec.items()}

    def _weigh(self, v: Counter) -> dict[str, float]:
        w = {g: (1 + math.log(c)) * self.idf.get(g, 1.0) for g, c in v.items()}
        norm = math.sqrt(sum(x * x for x in w.values())) or 1.0
        return {g: x / norm for g, x in w.items()}

    def score(self, query: str) -> dict[str, float]:
        q = self._weigh(_ngrams(query))
        return {i: sum(q.get(g, 0.0) * x for g, x in w.items()) for i, w in self.w.items()}


TOPIC_BOOST = 1.3   # tuned on the tune split only (1.0..1.3 swept; dev score flat or better at 1.3)


@dataclass
class Hit:
    id: str
    score: float
    bm25: float
    char: float
    dense: float = 0.0


class Retriever:
    """`embedder`, when given, is an object with `encode(list[str]) -> list[list[float]]` (e.g. multilingual-e5-small)."""

    def __init__(self, corpus: Corpus, embedder=None, w_bm25: float = 1.0, w_char: float = 0.4, w_dense: float = 1.0,
                 idf_power: float = 1.5, exp_weight: float = 0.6, b: float = 0.4):
        self.exp_weight = exp_weight
        self.corpus, self.embedder = corpus, embedder
        self.w = (w_bm25, w_char, w_dense)
        self.texts = {i: f"{s.id} {s.title} {s.group_title} {s.clean_text}" for i, s in corpus.sections.items()}
        # the section title counts three times: it is the strongest cue
        self.bm = BM25({i: _words(f"{s.title} {s.title} {s.title} {s.group_title} {s.clean_text}") + [s.id.lower()] + doc_aliases(f"{s.title} {s.clean_text}") + doc_ordinals(s.clean_text) for i, s in corpus.sections.items()}, b=b, idf_power=idf_power)
        self.ch = CharTfidf(self.texts)
        self.topics = {i: section_topics(i, s.title) for i, s in corpus.sections.items()}
        self.topic_boost = TOPIC_BOOST
        self.dense = None
        if embedder is not None:
            vecs = embedder.encode([f"passage: {t}" for t in self.texts.values()])
            self.dense = dict(zip(self.texts, vecs))

    # English function words: they occur in the protocol text but say nothing about the topic.
    FILLER = set("how what who why where when which can should would could will my me our their his her its am not no yes any all some one two have has had get got give done make want know tell please help much many yesterday today tomorrow".split())

    def has_evidence(self, query: str) -> bool:
        """False when not one topical word of the question occurs in the protocol book (nonsense, unrelated chat).
        Questions containing an Indic script are exempt: the character n-grams carry those."""
        if any("\u0900" <= ch <= "\u0dff" for ch in query):
            return True
        return any(len(w) >= 3 and w not in self.FILLER and not w.isdigit() and self.bm.df.get(w, 0) > 0
                   for w in _weighted_query(query, self.exp_weight))

    @staticmethod
    def _norm(d: dict[str, float]) -> dict[str, float]:
        m = max(d.values()) if d else 0.0
        return {k: (v / m if m > 0 else 0.0) for k, v in d.items()}

    def search(self, query: str, k: int = 3) -> list[Hit]:
        b = self._norm(self.bm.score(_weighted_query(query, self.exp_weight)))
        c = self._norm(self.ch.score(" ".join(expand(query))))
        d: dict[str, float] = {}
        if self.dense is not None:
            qv = self.embedder.encode([f"query: {query}"])[0]
            d = self._norm({i: max(0.0, sum(x * y for x, y in zip(qv, v))) for i, v in self.dense.items()})
        qt = topics_of(query)
        out = []
        for i in self.corpus.sections:
            s = self.w[0] * b.get(i, 0) + self.w[1] * c.get(i, 0) + (self.w[2] * d.get(i, 0) if d else 0)
            if qt and self.topics[i] & qt:
                s *= self.topic_boost            # the question names a topic and this section belongs to it
            out.append(Hit(i, s, b.get(i, 0), c.get(i, 0), d.get(i, 0)))
        out.sort(key=lambda h: -h.score)
        return out[:k]
