"""End-of-shift handover: sealed package -> ANM import -> acknowledgement. Synthetic data only."""
from __future__ import annotations

import json
import os
import tempfile

import pytest
from sqlalchemy import func, select

from app.models import AuditLog, Household, ShiftSubmission
from app.services.shift_package import build_package, hub_public_hex, verify_acknowledgement
from tests.conftest import household_payload, ADMIN

os.environ.setdefault("HUB_KEY_PATH", os.path.join(tempfile.mkdtemp(), "hub_key.pem"))

MEMBER = {"household_local_id": "SYN-H12", "full_name": "Synthetic Member", "age_years": 28, "gender": "FEMALE",
          "relationship_to_head": "WIFE", "clinical_tag": "ANC", "maternal_gestational_info": "34 weeks"}


@pytest.fixture()
def hub(client) -> str:
    return client.get("/v1/shifts/hub-key").json()["public_key_hex"]


def package(asha, hub, ops, **kw) -> bytes:
    return build_package(hub_public_der_hex=hub, device_key=asha.key, device_id=asha.device_id, org_code=asha.org_code,
                         worker_code=asha.worker_code, shift_id=kw.pop("shift_id", "SHIFT-2026-12-18"), shift_date=kw.pop("shift_date", "2026-12-18"),
                         ops=ops, **kw)


def ops_for(asha):
    return [asha.op("HOUSEHOLD", "SYN-H12", household_payload()), asha.op("HOUSEHOLD_MEMBER", "SYN-M1", MEMBER)]


def do_import(client, who, raw):
    return client.post("/v1/shifts/import", headers=who.h, content=raw)


def test_import_stores_records_and_returns_a_verifiable_acknowledgement(client, asha, anm, hub, db):
    r = do_import(client, anm, package(asha, hub, ops_for(asha)))
    assert r.status_code == 200, r.text
    body = r.json()
    assert not body["duplicate_package"] and body["acknowledgement"]["status"] == "ACCEPTED" and body["acknowledgement"]["applied"] == 2
    assert verify_acknowledgement(body["acknowledgement"], hub)
    assert db.scalar(select(func.count()).select_from(Household)) == 1
    assert db.scalar(select(func.count()).select_from(AuditLog)) == 1


def test_importing_the_same_file_twice_creates_nothing_new(client, asha, anm, hub, db):
    raw = package(asha, hub, ops_for(asha))
    first = do_import(client, anm, raw).json()
    second = do_import(client, anm, raw).json()
    assert second["duplicate_package"] and second["acknowledgement"]["checksum"] == first["acknowledgement"]["checksum"]
    assert db.scalar(select(func.count()).select_from(ShiftSubmission)) == 1
    assert db.scalar(select(func.count()).select_from(Household)) == 1


def test_a_new_package_repeating_old_op_ids_is_not_applied_twice(client, asha, anm, hub, db):
    ops = ops_for(asha)
    do_import(client, anm, package(asha, hub, ops))
    again = do_import(client, anm, package(asha, hub, ops, shift_id="SHIFT-RETRY-1")).json()
    assert again["acknowledgement"]["duplicate"] == 2 and again["acknowledgement"]["applied"] == 0
    assert db.scalar(select(func.count()).select_from(Household)) == 1


def test_a_changed_byte_is_refused(client, asha, anm, hub, db):
    doc = json.loads(package(asha, hub, ops_for(asha)))
    sealed = bytearray(__import__("base64").b64decode(doc["sealed"])); sealed[-1] ^= 1
    doc["sealed"] = __import__("base64").b64encode(bytes(sealed)).decode()
    r = do_import(client, anm, json.dumps(doc).encode())
    assert r.status_code == 422 and r.json()["detail"]["code"] in ("BAD_SIGNATURE", "TAMPERED")
    assert db.scalar(select(func.count()).select_from(Household)) == 0


def test_a_changed_header_is_refused(client, asha, anm, hub):
    doc = json.loads(package(asha, hub, ops_for(asha)))
    doc["header"]["package_id"] = "PKG-FORGED-0001"
    assert do_import(client, anm, json.dumps(doc).encode()).status_code == 422


def test_package_for_another_hub_is_refused(client, asha, anm):
    from cryptography.hazmat.primitives import serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    other = ec.generate_private_key(ec.SECP256R1()).public_key().public_bytes(
        serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo).hex()
    r = do_import(client, anm, package(asha, other, ops_for(asha)))
    assert r.status_code == 422 and r.json()["detail"]["code"] == "WRONG_HUB"


def test_a_package_from_an_unenrolled_phone_is_refused(client, asha, anm, hub):
    from cryptography.hazmat.primitives.asymmetric import ec
    raw = build_package(hub_public_der_hex=hub, device_key=ec.generate_private_key(ec.SECP256R1()), device_id="dev-unknown01",
                        org_code=asha.org_code, worker_code="ASHA-01", shift_id="SHIFT-X-1", shift_date="2026-12-18", ops=ops_for(asha))
    assert do_import(client, anm, raw).json()["detail"]["code"] == "UNKNOWN_DEVICE"


def test_a_package_signed_with_the_wrong_key_is_refused(client, asha, anm, hub):
    from cryptography.hazmat.primitives.asymmetric import ec
    raw = build_package(hub_public_der_hex=hub, device_key=ec.generate_private_key(ec.SECP256R1()), device_id=asha.device_id,
                        org_code=asha.org_code, worker_code=asha.worker_code, shift_id="SHIFT-X-1", shift_date="2026-12-18", ops=ops_for(asha))
    assert do_import(client, anm, raw).json()["detail"]["code"] == "BAD_SIGNATURE"


def test_an_asha_cannot_import_another_ashas_package(client, make_phone, asha, hub):
    other = make_phone("ASHA", "ASHA-02")
    r = do_import(client, other, package(asha, hub, ops_for(asha)))
    assert r.status_code == 403


def test_package_for_another_mandal_is_refused(client, make_phone, asha, hub):
    client.post("/v1/admin/organisations", headers=ADMIN, json={"code": "ORG-TWO", "name": "Other mandal (synthetic)"})
    other_anm = make_phone("ANM", "ANM-09", org_code="ORG-TWO")
    r = do_import(client, other_anm, package(asha, hub, ops_for(asha)))
    assert r.status_code == 403 and r.json()["detail"]["code"] == "WRONG_MANDAL"


def test_nothing_readable_in_the_file(client, asha, hub):
    raw = package(asha, hub, ops_for(asha))
    assert b"Synthetic Member" not in raw and b"Synthetic Head" not in raw and b"34 weeks" not in raw


def test_partial_package_is_flagged_and_good_records_are_kept(client, asha, anm, hub, db):
    ops = ops_for(asha) + [asha.op("HOUSEHOLD", "SYN-H99", household_payload(is_synthetic=False))]
    body = do_import(client, anm, package(asha, hub, ops)).json()
    assert body["acknowledgement"]["status"] == "PARTIAL" and body["acknowledgement"]["rejected"] == 1
    assert {h.local_id for h in db.scalars(select(Household))} == {"SYN-H12"}


def test_anm_lists_and_reviews_and_asha_sees_only_her_own(client, make_phone, asha, anm, hub):
    asha2 = make_phone("ASHA", "ASHA-02")
    do_import(client, anm, package(asha, hub, ops_for(asha)))
    do_import(client, anm, package(asha2, hub, [asha2.op("HOUSEHOLD", "SYN-H77", household_payload())]))
    rows = client.get("/v1/shifts", headers=anm.h).json()["submissions"]
    assert {r["worker"] for r in rows} == {"ASHA-01", "ASHA-02"}
    assert [r["worker"] for r in client.get("/v1/shifts", headers=asha.h).json()["submissions"]] == ["ASHA-01"]
    assert client.post(f"/v1/shifts/{rows[0]['id']}/review", headers=asha.h).status_code == 403
    assert client.post(f"/v1/shifts/{rows[0]['id']}/review", headers=anm.h).json()["review_status"] == "REVIEWED"


def test_unauthenticated_import_is_refused(client, asha, hub):
    assert client.post("/v1/shifts/import", content=package(asha, hub, ops_for(asha))).status_code == 401


@pytest.mark.skipif(not os.environ.get("HUB_TEST_DATABASE_URL"), reason="needs PostgreSQL (real concurrent connections)")
def test_concurrent_imports_of_one_package_store_it_once(client, asha, anm, hub, db):
    import concurrent.futures as cf
    raw = package(asha, hub, ops_for(asha))
    db.rollback()
    with cf.ThreadPoolExecutor(6) as pool:
        replies = list(pool.map(lambda _: do_import(client, anm, raw), range(6)))
    assert all(r.status_code == 200 for r in replies), [r.text[:120] for r in replies]
    db.rollback()
    assert db.scalar(select(func.count()).select_from(ShiftSubmission)) == 1
    assert db.scalar(select(func.count()).select_from(Household)) == 1
    assert len({r.json()["acknowledgement"]["checksum"] for r in replies}) == 1


def test_a_failed_import_leaves_no_partial_state(client, asha, anm, hub, db):
    doc = json.loads(package(asha, hub, ops_for(asha)))
    doc["signature"] = "00" * 70
    assert do_import(client, anm, json.dumps(doc).encode()).status_code == 422
    db.rollback()
    assert db.scalar(select(func.count()).select_from(ShiftSubmission)) == 0
    assert db.scalar(select(func.count()).select_from(Household)) == 0


def test_visits_and_appointments_travel_in_a_package_and_need_their_household(client, asha, anm, hub, db):
    from app.models import Appointment, Visit
    visit = {"household_local_id": "SYN-H12", "member_name": "Synthetic Member", "visit_type": "ANC", "priority": "HIGH",
             "visit_status": "COMPLETED", "reason_summary": "routine", "clinical_notes": "synthetic note", "recorded_bp": "120/80",
             "recorded_temp_c": "36.8", "completed_at": "2026-12-18T09:30:00Z"}
    appt = {"household_local_id": "SYN-H12", "beneficiary_name": "Synthetic Member", "category": "ANC", "title": "ANC check-up",
            "due_date_label": "Today", "location_label": "Sub-centre", "is_completed": False}
    ops = ops_for(asha) + [asha.op("VISIT", "SYN-V1", visit), asha.op("APPOINTMENT", "SYN-A1", appt)]
    body = do_import(client, anm, package(asha, hub, ops)).json()
    assert body["acknowledgement"]["status"] == "ACCEPTED" and body["acknowledgement"]["applied"] == 4
    assert db.scalar(select(func.count()).select_from(Visit)) == 1 and db.scalar(select(func.count()).select_from(Appointment)) == 1
    orphan = [asha.op("VISIT", "SYN-V2", {**visit, "household_local_id": "SYN-NOPE"})]
    assert do_import(client, anm, package(asha, hub, orphan, shift_id="SHIFT-ORPHAN")).json()["acknowledgement"]["status"] == "REJECTED"
