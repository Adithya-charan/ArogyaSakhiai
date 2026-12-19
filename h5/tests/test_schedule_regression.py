"""Guards the schedule/ordinal retrieval work: scores on tests/retrieval_schedule_cases.jsonl must not fall below what was measured."""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
import eval_retrieval as ev

OUT = ev.evaluate()


def rate(split, key):
    m = OUT[split]
    return m[key] / m["answerable"]


def test_tune_split_floor():
    assert rate("tune", "top1") >= 0.85 and rate("tune", "r3") >= 0.93 and rate("tune", "cit") >= 0.87


def test_heldout_split_floor():
    assert rate("heldout", "top1") >= 0.72 and rate("heldout", "r5") >= 0.95 and rate("heldout", "cit") >= 0.73


def test_unsupported_questions_answered_not_worse_than_before():
    assert OUT["tune"]["answered_unsupported"] <= 2 and OUT["heldout"]["answered_unsupported"] == 0


def test_dose_code_and_trimester_ordinals():
    e = ev.E
    assert e.answer("second dose of pentavalent").cited_section_ids[0] == "IMM-2.2"
    # "third trimester" is a stage of pregnancy, not the third check-up
    from h5engine.qu import ordinal_positions
    assert ordinal_positions("second or third trimester") == []
    assert [n for _, n in ordinal_positions("teesra ANC kab hai")] == [3]
    assert [n for _, n in ordinal_positions("పెంటా రెండవ డోస్")] == [2]
