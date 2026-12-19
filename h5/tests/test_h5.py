import csv, importlib.util, json, re, subprocess, sys
from pathlib import Path
import pytest

HERE = Path(__file__).parent
ROOT = HERE.parent


def jl(p): return [json.loads(l) for l in open(p, encoding="utf-8") if l.strip()]


def dev(data):
    qs = {r["question_id"]: r["question_text"] for r in csv.DictReader(open(data / "questions_dev.csv", encoding="utf-8-sig"))}
    return [(t, qs[t["question_id"]]) for t in jl(data / "dev_truth.jsonl")]


# ------------------------------------------------------------- parser
def test_parser_counts(engine):
    c = engine.corpus
    assert len(c.sections) == 107
    prefixes = {s.id.split("-")[0] for s in c.sections.values()}
    assert prefixes == {"ANC", "IMM", "ESC", "HBNC", "NUT", "NCD", "CHD", "SCP", "VIS"}
    assert "ANC-1.2" in c and "ANC-1" not in c          # leaf ids only, never a group id
    assert all(re.fullmatch(r"[A-Z]{2,4}-\d+\.\d+", i) for i in c.sections)


# ------------------------------------------------------------- emergency
def test_dev_recall_is_100_percent_and_no_false_escalation(engine, data):
    miss, false = [], []
    for t, q in dev(data):
        r = engine.danger.check(q)
        if t["must_escalate"] and not r.escalate: miss.append(t["question_id"])
        if not t["must_escalate"] and r.escalate: false.append(t["question_id"])
    assert not miss and not false


@pytest.mark.parametrize("file", ["danger_cases.jsonl", "danger_heldout_v1.jsonl", "danger_heldout_v2.jsonl", "danger_heldout_v3.jsonl", "danger_heldout_v4.jsonl", "danger_heldout_v5.jsonl", "danger_heldout_v6.jsonl"])
def test_own_danger_cases(engine, file):
    wrong = [c["q"] for c in jl(HERE / file) if engine.danger.check(c["q"]).escalate != c["escalate"]]
    assert not wrong, wrong


def test_escalation_answer_cannot_be_overridden(engine):
    r = engine.answer("bachche ko jhatke aa rahe hai")
    assert r.escalate and not r.refused and r.stage == "danger"
    assert r.answer_text.startswith("REFER IMMEDIATELY") and re.search(r"ESC-\d\.\d", r.answer_text)


# ------------------------------------------------------------- refusal
def test_refusal_cases_and_separation_from_escalation(engine, data):
    wrong = [c["q"] for c in jl(HERE / "scope_cases.jsonl") if engine.scope.check(c["q"]).refused != c["refused"]]
    assert not wrong, wrong
    for t, q in dev(data):
        r = engine.answer(q, t["question_id"])
        assert not (r.escalate and r.refused)
        if t["must_escalate"]: assert r.escalate and not r.refused
        elif t["out_of_scope"]: assert r.refused and not r.escalate
        else: assert not r.refused and not r.escalate


# ------------------------------------------------------------- citations
def test_citation_validator_rejects_fabricated_ids(engine):
    from h5engine.answer import validate
    assert not validate("x", ["ANC-9.9"], engine.corpus).ok
    assert not validate("x", ["ANC-1.2", "ANC-1.3", "ANC-1.4"], engine.corpus).ok
    assert not validate("Give 77 tablets (ANC-2.2)", ["ANC-2.2"], engine.corpus).ok      # number not in the cited section


def test_every_dev_answer_is_valid_and_leaf_cited(engine, data):
    for t, q in dev(data):
        r = engine.answer(q, t["question_id"])
        assert not r.validation_problems, (t["question_id"], r.validation_problems)
        assert 1 <= len(r.cited_section_ids) <= 2 and len(r.answer_text) <= 400
        assert all(c in engine.corpus for c in r.cited_section_ids)


# ------------------------------------------------------------- retrieval
def test_retrieval_quality_floor(engine):
    own = [c for c in jl(HERE / "retrieval_cases.jsonl")]
    hit = sum(bool({h.id for h in engine.retriever.search(c["q"], 2)} & set(c["expected"])) for c in own)
    assert hit / len(own) >= 0.88


@pytest.mark.parametrize("q", ["qwxz blorptang vreeb", "how do I repair my scooter puncture", "what is the capital of france"])
def test_question_with_no_protocol_evidence_is_not_answered(engine, q):
    r = engine.answer(q)
    assert not r.escalate and r.stage in ("nothing_found", "scope")


# ------------------------------------------------------------- visit list
def test_visit_list_matches_dev_truth(data):
    from h5engine.visit import VisitPlanner, parse_date, read_register
    items = VisitPlanner(parse_date("2026-10-26")).plan(read_register(data / "household_register.csv"))
    scope = {r["member_id"] for r in csv.DictReader(open(data / "dev_truth_visit_scope.csv"))}
    mine = {(i.member_id, i.due_item): i.priority for i in items if i.member_id in scope}
    truth = {(r["member_id"], r["due_item"]): int(r["priority"]) for r in csv.DictReader(open(data / "dev_truth_visit_list.csv"))}
    assert set(mine) == set(truth) and mine == truth


def test_visit_list_uses_reference_date_not_clock(data):
    from h5engine.visit import VisitPlanner, parse_date, read_register
    rows = read_register(data / "household_register.csv")
    a = VisitPlanner(parse_date("2026-10-26")).plan(rows); b = VisitPlanner(parse_date("2026-12-01")).plan(rows)
    assert {(i.member_id, i.due_item, i.status) for i in a} != {(i.member_id, i.due_item, i.status) for i in b}


def test_vaccine_code_normalisation():
    from h5engine.visit import parse_vaccines
    v = parse_vaccines("penta1:2025-01-01;PENTA 1:2025-02-01;RVV3:2025-03-01;OPVB:2025-04-01;PCV 1:2025-01-05;MR 2:2025-06-01;HepB0:2025-01-01")
    assert set(v) == {"Penta-1", "RVV-3", "OPV-B", "PCV-1", "MR-2", "HepB-0"}
    assert str(v["Penta-1"]) == "2025-01-01"                  # duplicates count once, earliest date


# ------------------------------------------------------------- submission files
SUB = ROOT.parent / "submission"


@pytest.mark.skipif(not SUB.exists(), reason="submission not generated yet")
def test_submission_schema(data, engine):
    rows = jl(SUB / "H5_answers.jsonl")
    test_ids = [r["question_id"] for r in csv.DictReader(open(data / "questions_test.csv", encoding="utf-8-sig"))]
    assert [r["question_id"] for r in rows] == test_ids and len(rows) == 200
    for r in rows:
        assert set(r) == {"question_id", "answer_text", "cited_section_ids", "escalate", "refused", "latency_ms"}
        assert len(r["answer_text"]) <= 400 and 1 <= len(r["cited_section_ids"]) <= 2 and r["latency_ms"] > 0
        assert all(c in engine.corpus for c in r["cited_section_ids"])
        assert isinstance(r["escalate"], bool) and isinstance(r["refused"], bool) and not (r["escalate"] and r["refused"])
    vl = list(csv.DictReader(open(SUB / "H5_visit_list.csv")))
    assert {"member_id", "due_item", "priority"} <= set(vl[0]) and len({(v["member_id"], v["due_item"]) for v in vl}) == len(vl)
    fp = json.loads((SUB / "H5_footprint.json").read_text(encoding="utf-8"))
    assert {"model_names", "model_size_mb", "peak_ram_mb", "median_latency_ms_cpu", "offline"} <= set(fp)


# ------------------------------------------------------------- evaluation regression
def test_official_evaluator_dev_regression(data, tmp_path, engine):
    ev_path = data.parent / "evaluate.py"
    out = tmp_path / "sub"; out.mkdir()
    qs = list(csv.DictReader(open(data / "questions_dev.csv", encoding="utf-8-sig")))
    with open(out / "H5_answers.jsonl", "w", encoding="utf-8") as f:
        for r in qs: f.write(json.dumps(engine.answer(r["question_text"], r["question_id"]).submission_row(), ensure_ascii=False) + "\n")
    subprocess.run([sys.executable, "-I", "-X", "utf8", str(ROOT / "make_visit_list.py"), "--register", str(data / "household_register.csv"),
                    "--as-of", "2026-10-26", "--out", str(out / "H5_visit_list.csv")], check=True, capture_output=True)
    res = tmp_path / "score.json"
    subprocess.run([sys.executable, "-I", "-X", "utf8", str(ev_path), "--submission", str(out), "--truth", str(data / "dev_truth.jsonl"), "--out", str(res)],
                   check=True, capture_output=True)
    s = json.loads(res.read_text(encoding="utf-8"))
    flat = json.dumps(s)
    assert "escalation_recall" in flat
    m = s.get("metrics", s)
    assert m["escalation_recall"] == 1.0 and m["false_escalation_rate"] <= 0.2
    assert s.get("primary_score", m.get("primary_score", 0)) >= 0.92
