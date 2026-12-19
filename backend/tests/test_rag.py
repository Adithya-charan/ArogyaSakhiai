"""Hub RAG: the model is never consulted for emergencies or refusals, and a bad draft never reaches a worker."""
from __future__ import annotations

import pytest

from app.services import rag  # noqa: E402

try:
    rag.get_engine()
except Exception:  # noqa: BLE001
    pytest.skip("H5 engine or protocol library not available", allow_module_level=True)

BCG = "When should a newborn get the BCG vaccine?"


def boom(prompt):  # noqa: ARG001
    raise AssertionError("the model must not be called here")


def test_emergency_is_decided_without_the_model():
    r = rag.answer("पेट में बच्चा हिल नहीं रहा, क्या करें?", generator=boom)
    assert r.escalate and r.mode == "EXTRACTIVE" and r.stage == "danger"


def test_out_of_scope_is_refused_without_the_model():
    r = rag.answer("Which cricket team will win the world cup?", generator=boom)
    assert r.refused and r.mode == "EXTRACTIVE"


def test_a_grounded_draft_is_accepted():
    r = rag.answer(BCG, generator=lambda p: "BCG is given at birth or as early as possible, up to one year of age (IMM-2.1).")
    assert r.mode == "GENERATIVE" and r.cited[0] == "IMM-2.1" and not r.problems


def test_a_draft_with_an_invented_number_is_rejected_and_the_extractive_answer_served():
    r = rag.answer(BCG, generator=lambda p: "Give BCG at birth and a booster at 9 months (IMM-2.1).")
    assert r.mode == "EXTRACTIVE_FALLBACK" and any("9" in p for p in r.problems) and "9 months" not in r.text


def test_a_draft_citing_an_unseen_section_is_rejected():
    r = rag.answer(BCG, generator=lambda p: "BCG is given at birth (ESC-1.1).")
    assert r.mode == "EXTRACTIVE_FALLBACK"


def test_a_draft_without_citation_is_rejected():
    r = rag.answer(BCG, generator=lambda p: "BCG is given at birth or as early as possible.")
    assert r.mode == "EXTRACTIVE_FALLBACK" and "no section cited" in r.problems


def test_model_failure_falls_back_not_errors():
    def down(prompt): raise ConnectionRefusedError("ollama is off")
    r = rag.answer(BCG, generator=down)
    assert r.mode == "EXTRACTIVE_FALLBACK" and r.text and r.cited


def test_generation_can_be_switched_off():
    assert rag.answer(BCG, generate=False, generator=boom).mode == "EXTRACTIVE"


def test_ask_endpoint_requires_a_signed_in_phone_and_labels_the_source(client, asha, monkeypatch):
    assert client.post("/v1/ask", json={"question": BCG}).status_code in (401, 403)
    monkeypatch.setattr(rag, "ollama_generate", lambda p, **k: "BCG is given at birth or as early as possible, up to one year of age (IMM-2.1).")
    r = client.post("/v1/ask", headers=asha.h, json={"question": BCG}).json()
    assert r["mode"] == "GENERATIVE" and "local model" in r["source_label"] and r["cited_section_ids"] == ["IMM-2.1"]
