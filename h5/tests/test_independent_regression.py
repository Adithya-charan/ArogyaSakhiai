"""Floors on tests/independent_eval_cases.jsonl (authored by a separate agent from the protocol text only).
The file was used for diagnosis after its first run, so it is no longer a blind set for the failure classes fixed since:
these floors guard against regressions, they do not prove general reliability."""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
import eval_independent as ei

OUT = ei.evaluate()


def rate(lang, key):
    m = OUT[lang]
    return m[key] / m["ans"]


def test_overall_floors():
    assert rate("ALL", "r5") >= 0.98 and rate("ALL", "cit") >= 0.94 and rate("ALL", "top1") >= 0.84


def test_each_language_floor():
    for lang in ("en", "hi", "hinglish", "te", "te_roman"):
        assert rate(lang, "cit") >= 0.9, lang


def test_unsupported_questions_are_not_answered():
    assert OUT["ALL"]["uns_answered"] == 0


def test_hepatitis_b_birth_dose_is_not_refused():
    assert ei.E.answer("Within how many hours of birth should the Hepatitis B birth dose be given?").stage == "retrieval"
