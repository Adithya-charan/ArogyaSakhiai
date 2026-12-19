from __future__ import annotations

import time
from datetime import timedelta

from cryptography.hazmat.primitives.asymmetric import ec
from sqlalchemy import select

from app.core import security
from app.core.config import get_settings
from app.database.base import utcnow
from app.models import Device, EnrolmentCode, Worker
from tests.conftest import ADMIN, Phone


def test_admin_api_refuses_without_the_key(client):
    assert client.post("/v1/admin/organisations", json={"code": "ABC", "name": "x"}).status_code == 401
    assert client.post("/v1/admin/organisations", headers={"X-Admin-Key": "wrong"}, json={"code": "ABC", "name": "x"}).status_code == 401


def test_admin_api_is_off_when_no_key_is_configured(client, monkeypatch):
    monkeypatch.setattr(get_settings(), "admin_api_key", None)
    assert client.post("/v1/admin/organisations", headers=ADMIN, json={"code": "ABC", "name": "x"}).status_code == 503


def test_enrol_then_sign_in(client, org):
    phone = Phone(client, "ASHA-01", "ASHA", org)
    reply = phone.enrol()
    assert reply.status_code == 201 and reply.json() == {"worker_code": "ASHA-01", "role": "ASHA", "org_code": org}
    phone.login()
    me = client.get("/v1/workers/me", headers=phone.h).json()
    assert me["worker_code"] == "ASHA-01" and me["role"] == "ASHA"


def test_an_enrolment_code_works_once(client, org):
    code = client.post("/v1/admin/enrolments", headers=ADMIN, json={"org_code": org, "worker_code": "ASHA-01", "role": "ASHA"}).json()["code"]
    assert Phone(client, "ASHA-01", "ASHA", org).enrol(code).status_code == 201
    assert Phone(client, "ASHA-01", "ASHA", org).enrol(code).status_code == 401


def test_only_a_hash_of_the_code_is_stored(client, org, db):
    code = client.post("/v1/admin/enrolments", headers=ADMIN, json={"org_code": org, "worker_code": "ASHA-01", "role": "ASHA"}).json()["code"]
    stored = db.scalar(select(EnrolmentCode))
    assert code.replace("-", "") not in stored.code_hash and stored.code_hash == security.hash_code(code)


def test_an_expired_code_is_refused(client, org, db):
    code = client.post("/v1/admin/enrolments", headers=ADMIN, json={"org_code": org, "worker_code": "ASHA-01", "role": "ASHA"}).json()["code"]
    row = db.scalar(select(EnrolmentCode))
    row.expires_at = utcnow() - timedelta(minutes=1)
    db.commit()
    assert Phone(client, "ASHA-01", "ASHA", org).enrol(code).status_code == 401


def test_enrol_needs_proof_of_the_private_key(client, org):
    code = client.post("/v1/admin/enrolments", headers=ADMIN, json={"org_code": org, "worker_code": "ASHA-01", "role": "ASHA"}).json()["code"]
    phone = Phone(client, "ASHA-01", "ASHA", org)
    other = ec.generate_private_key(ec.SECP256R1())
    reply = client.post("/v1/auth/enrol", json={
        "enrolment_code": code, "device_id": phone.device_id, "public_key_hex": phone.public_hex,
        "signature": phone.sign(security.enrol_message(phone.device_id, phone.public_hex, code), key=other)})
    assert reply.status_code == 401


def test_the_same_device_cannot_enrol_twice(client, org):
    phone = Phone(client, "ASHA-01", "ASHA", org)
    assert phone.enrol().status_code == 201
    assert phone.enrol().status_code == 409


def test_a_worker_id_keeps_its_role(client, org):
    assert Phone(client, "ASHA-01", "ASHA", org).enrol().status_code == 201
    assert Phone(client, "ASHA-01", "ANM", org).enrol().status_code == 409


def _challenge(client, phone):
    return client.post("/v1/auth/challenge", json={"device_id": phone.device_id}).json()["challenge"]


def test_signing_in_with_someone_elses_key_fails(client, asha):
    challenge = _challenge(client, asha)
    forged = asha.sign(security.auth_message(asha.device_id, challenge), key=ec.generate_private_key(ec.SECP256R1()))
    reply = client.post("/v1/auth/token", json={"device_id": asha.device_id, "challenge": challenge, "signature": forged})
    assert reply.status_code == 401 and reply.json()["detail"] == "authentication failed"


def test_a_challenge_for_another_device_is_refused(client, asha, anm):
    challenge = _challenge(client, anm)
    reply = client.post("/v1/auth/token", json={"device_id": asha.device_id, "challenge": challenge,
                                                  "signature": asha.sign(security.auth_message(asha.device_id, challenge))})
    assert reply.status_code == 401


def test_a_tampered_or_expired_challenge_is_refused(client, asha, monkeypatch):
    challenge = _challenge(client, asha)
    tampered = challenge[:-1] + ("0" if challenge[-1] != "0" else "1")
    reply = client.post("/v1/auth/token", json={"device_id": asha.device_id, "challenge": tampered,
                                                  "signature": asha.sign(security.auth_message(asha.device_id, tampered))})
    assert reply.status_code == 401
    real = time.time
    monkeypatch.setattr(time, "time", lambda: real() + 3600)
    reply = client.post("/v1/auth/token", json={"device_id": asha.device_id, "challenge": challenge,
                                                  "signature": asha.sign(security.auth_message(asha.device_id, challenge))})
    assert reply.status_code == 401


def test_unknown_device_gets_a_challenge_but_no_token(client):
    ghost = Phone(client, "X", "ASHA", "ORG-ONE")
    challenge = _challenge(client, ghost)
    reply = client.post("/v1/auth/token", json={"device_id": ghost.device_id, "challenge": challenge,
                                                  "signature": ghost.sign(security.auth_message(ghost.device_id, challenge))})
    assert reply.status_code == 401


def test_protected_routes_need_a_valid_token(client, asha):
    assert client.get("/v1/workers/me").status_code == 401
    assert client.get("/v1/workers/me", headers={"Authorization": "Bearer not-a-token"}).status_code == 401
    assert client.get("/v1/sync/pull").status_code == 401


def test_a_token_signed_with_another_secret_is_refused(client, asha):
    principal = security.Principal(asha_id(client, asha), asha_org(client, asha), security.Role.ASHA, "ASHA-01", asha.device_id)
    forged, _ = security.issue_token("a-completely-different-secret-value-0123456789", principal, 5)
    assert client.get("/v1/workers/me", headers={"Authorization": f"Bearer {forged}"}).status_code == 401


def asha_id(client, phone):
    from app.database import session as s
    from sqlalchemy.orm import Session

    with Session(s._engine) as db:
        return db.scalar(select(Worker).where(Worker.worker_code == phone.worker_code)).id


def asha_org(client, phone):
    from app.database import session as s
    from sqlalchemy.orm import Session

    with Session(s._engine) as db:
        return db.scalar(select(Worker).where(Worker.worker_code == phone.worker_code)).org_id


def test_a_revoked_phone_stops_working_at_once(client, asha, db):
    assert client.get("/v1/workers/me", headers=asha.h).status_code == 200
    device = db.scalar(select(Device).where(Device.device_id == asha.device_id))
    device.revoked_at = utcnow()
    db.commit()
    assert client.get("/v1/workers/me", headers=asha.h).status_code == 401
    challenge = _challenge(client, asha)
    assert client.post("/v1/auth/token", json={"device_id": asha.device_id, "challenge": challenge,
                                                 "signature": asha.sign(security.auth_message(asha.device_id, challenge))}).status_code == 401


def test_a_disabled_worker_stops_working_at_once(client, asha, db):
    worker = db.scalar(select(Worker).where(Worker.worker_code == "ASHA-01"))
    worker.status = "DISABLED"
    db.commit()
    assert client.get("/v1/workers/me", headers=asha.h).status_code == 401


def test_the_pairing_code_is_not_a_credential(client, asha):
    # The 6-digit code two phones compare on screen has no place in cloud sign-in.
    reply = client.post("/v1/auth/token", json={"device_id": asha.device_id, "challenge": "123456", "signature": "ab" * 40})
    assert reply.status_code in (401, 422)


def test_security_helpers():
    secret = "s" * 40
    challenge = security.make_challenge(secret, "dev-1", now=1000)
    assert security.check_challenge(secret, "dev-1", challenge, 60, now=1030)
    assert not security.check_challenge(secret, "dev-1", challenge, 60, now=1100)
    assert not security.check_challenge(secret, "dev-2", challenge, 60, now=1030)
    assert not security.check_challenge(secret, "dev-1", "junk", 60)
    assert security.normalise_code("abcd-efgh-2345") == "ABCDEFGH2345"
    assert security.can(security.Role.ANM, security.Permission.REVIEW_CONFLICT)
    assert not security.can(security.Role.ASHA, security.Permission.REVIEW_CONFLICT)
    assert not security.can(security.Role.ANM, security.Permission.CREATE_REFERRAL)
