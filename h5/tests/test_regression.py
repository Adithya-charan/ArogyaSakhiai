"""Regression guards for supported questions, scope refusals and the adversarial set (see tests/run_adversarial.py).
The snapshot lists what the engine answered correctly when it was written; none of those may start failing."""
import json, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT)); sys.path.insert(0, str(ROOT / "tests"))
import pytest
from h5engine.pipeline import Engine
import run_adversarial

SNAP = json.loads((ROOT / "tests/regression_supported_snapshot.json").read_text(encoding="utf-8"))
ENGINE = run_adversarial.e


def test_supported_dev_questions_are_never_refused_or_escalated():
    for c in SNAP["dev_supported"]:
        r = ENGINE.answer(c["q"])
        assert r.stage == "retrieval" and not r.refused and not r.escalate, c["q"]
        if c["hit"]:
            assert set(r.cited_section_ids) & set(c["expected"]), c["q"]


def test_own_retrieval_cases_that_passed_still_pass():
    expected = {json.loads(l)["q"]: json.loads(l)["expected"] for l in open(ROOT / "tests/retrieval_cases.jsonl", encoding="utf-8")}
    for q in SNAP["own_top2_pass"]:
        r = ENGINE.answer(q)
        assert r.stage == "retrieval" and set(r.cited_section_ids[:2]) & set(expected[q]), q


def test_adversarial_set_has_at_least_100_cases_and_all_pass():
    rows = [json.loads(l) for l in open(ROOT / "tests/adversarial_cases.jsonl", encoding="utf-8")]
    assert len(rows) >= 100
    bad = [c["q"] for c in rows if not run_adversarial.verdict(c)[0]]
    assert not bad, bad


def test_numeric_range_row_is_chosen_for_age_and_value():
    a = ENGINE.answer("8 mahine ke bachche ko khansi hai, kitni saans tez maani jaati hai").answer_text
    assert "50 breaths per minute" in a or "50 per minute" in a
    b = ENGINE.answer("meri beneficiary 8 mahine ki pregnant hai, jaanch me uska Hb 8.6 aaya hai").answer_text
    assert "7.0" in b and "9.9" in b
