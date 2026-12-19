"""Extra security checks for the hub: session expiry, role limits, cross-mandal isolation, and error privacy."""
from __future__ import annotations

import uuid

from app.core.config import get_settings
from app.core.security import Principal, Role, issue_token
from tests.conftest import ADMIN
from tests.test_shifts import do_import, hub, ops_for, package  # noqa: F401


def test_an_expired_access_token_is_refused(client, asha, db):
    from sqlalchemy import select
    from app.models import Worker
    w = db.scalar(select(Worker).where(Worker.worker_code == asha.worker_code))
    secret = get_settings().jwt_secret_value
    fresh, _ = issue_token(secret, Principal(w.id, w.org_id, Role.ASHA, w.worker_code, asha.device_id), 10)
    old, _ = issue_token(secret, Principal(w.id, w.org_id, Role.ASHA, w.worker_code, asha.device_id), -5)
    assert client.get("/v1/workers/me", headers={"Authorization": f"Bearer {fresh}"}).status_code == 200
    assert client.get("/v1/workers/me", headers={"Authorization": f"Bearer {old}"}).status_code == 401


def test_a_garbage_token_is_refused(client):
    assert client.get("/v1/shifts", headers={"Authorization": "Bearer not.a.token"}).status_code == 401


def test_an_asha_cannot_review_a_shift(client, asha, anm, hub):
    do_import(client, anm, package(asha, hub, ops_for(asha)))
    sid = client.get("/v1/shifts", headers=asha.h).json()["submissions"][0]["id"]
    assert client.post(f"/v1/shifts/{sid}/review", headers=asha.h).status_code == 403


def test_a_phone_of_another_mandal_cannot_import_or_read(client, asha, anm, hub, make_phone):
    client.post("/v1/admin/organisations", headers=ADMIN, json={"code": "ORG-TWO", "name": "Other (synthetic)"})
    other_anm = make_phone("ANM", "ANM-09", "ORG-TWO")
    assert do_import(client, other_anm, package(asha, hub, ops_for(asha))).status_code in (403, 422)
    assert client.get("/v1/shifts", headers=other_anm.h).json()["submissions"] == []


def test_errors_do_not_echo_patient_text_or_internals(client, asha, anm, hub):
    r = do_import(client, anm, b'{"head_name":"Synthetic Patient Name","bad":true}')
    body = r.text
    assert r.status_code in (400, 422) and "Synthetic Patient Name" not in body and "Traceback" not in body and "sqlalchemy" not in body.lower()


def test_dashboard_admin_key_is_not_accepted_as_a_phone_token(client):
    assert client.get("/v1/shifts", headers={"Authorization": "Bearer unit-test-admin-key"}).status_code == 401
