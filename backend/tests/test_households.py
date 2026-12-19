from __future__ import annotations

from sqlalchemy import func, select

from app.models import Household, SyncConflict
from tests.conftest import household_payload

BODY = {"local_id": "SYN-H12", **household_payload()}


def test_create_then_retrieve(client, asha):
    created = client.post("/v1/households", headers=asha.h, json=BODY)
    assert created.status_code == 201
    assert created.json()["outcome"] == "APPLIED" and created.json()["household"]["revision"] == 1
    got = client.get("/v1/households/SYN-H12", headers=asha.h)
    assert got.status_code == 200
    data = got.json()
    assert data["head_name"] == "Synthetic Head One" and data["owner_worker_code"] == "ASHA-01" and data["members"] == []
    page = client.get("/v1/households?limit=10", headers=asha.h).json()
    assert page["total"] == 1 and page["items"][0]["local_id"] == "SYN-H12"


def test_repeating_the_same_create_changes_nothing(client, asha, db):
    client.post("/v1/households", headers=asha.h, json=BODY)
    again = client.post("/v1/households", headers=asha.h, json=BODY)
    assert again.status_code == 200 and again.json()["outcome"] == "DUPLICATE"
    assert db.scalar(select(func.count()).select_from(Household)) == 1


def test_update_with_the_right_revision(client, asha):
    client.post("/v1/households", headers=asha.h, json=BODY)
    changed = {**BODY, "total_members": 5, "base_revision": 1}
    reply = client.put("/v1/households/SYN-H12", headers=asha.h, json=changed)
    assert reply.status_code == 200 and reply.json()["household"]["revision"] == 2 and reply.json()["household"]["total_members"] == 5


def test_a_stale_update_is_refused_and_both_versions_are_kept(client, asha, db):
    client.post("/v1/households", headers=asha.h, json=BODY)
    client.put("/v1/households/SYN-H12", headers=asha.h, json={**BODY, "total_members": 5, "base_revision": 1})
    stale = client.put("/v1/households/SYN-H12", headers=asha.h, json={**BODY, "total_members": 9, "base_revision": 1})
    assert stale.status_code == 409
    assert stale.json()["detail"]["current_revision"] == 2 and stale.json()["detail"]["conflict_id"].startswith("CF-")
    # nothing was overwritten, and the losing version is on record for the ANM
    assert client.get("/v1/households/SYN-H12", headers=asha.h).json()["total_members"] == 5
    conflict = db.scalar(select(SyncConflict))
    assert conflict.entity_type == "HOUSEHOLD" and not conflict.resolved
    assert {v["source"] for v in conflict.versions} == {"SERVER", "CLIENT"}
    assert {v["data"]["total_members"] for v in conflict.versions} == {5, 9}


def test_a_blind_overwrite_is_not_allowed(client, asha):
    client.post("/v1/households", headers=asha.h, json=BODY)
    assert client.put("/v1/households/SYN-H12", headers=asha.h, json={**BODY, "total_members": 7}).status_code == 428


def test_only_synthetic_records_are_accepted(client, asha, db):
    reply = client.post("/v1/households", headers=asha.h, json={**BODY, "is_synthetic": False})
    assert reply.status_code == 422 and "synthetic" in reply.json()["detail"]
    assert db.scalar(select(func.count()).select_from(Household)) == 0


def test_unknown_fields_and_bad_values_are_refused(client, asha):
    assert client.post("/v1/households", headers=asha.h, json={**BODY, "aadhaar": "1234"}).status_code == 422
    assert client.post("/v1/households", headers=asha.h, json={**BODY, "total_members": -1}).status_code == 422
    assert client.post("/v1/households", headers=asha.h, json={**BODY, "local_id": "has space"}).status_code == 422
    assert client.post("/v1/households", headers=asha.h, json={k: v for k, v in BODY.items() if k != "head_name"}).status_code == 422


def test_a_household_belongs_to_its_organisation(client, make_phone, asha):
    client.post("/v1/admin/organisations", headers={"X-Admin-Key": "unit-test-admin-key"}, json={"code": "ORG-TWO", "name": "Other district"})
    client.post("/v1/households", headers=asha.h, json=BODY)
    outsider = make_phone("ASHA", "ASHA-01", org_code="ORG-TWO")
    assert client.get("/v1/households/SYN-H12", headers=outsider.h).status_code == 404
    assert client.get("/v1/households", headers=outsider.h).json()["total"] == 0


def test_another_worker_cannot_edit_a_record_they_do_not_own(client, make_phone, asha):
    client.post("/v1/households", headers=asha.h, json=BODY)
    other = make_phone("ASHA", "ASHA-02")
    reply = client.put("/v1/households/SYN-H12", headers=other.h, json={**BODY, "total_members": 8, "base_revision": 1})
    assert reply.status_code == 403
    assert client.get("/v1/households/SYN-H12", headers=asha.h).json()["total_members"] == 4


def test_pagination(client, asha):
    for i in range(7):
        client.post("/v1/households", headers=asha.h, json={**BODY, "local_id": f"SYN-H{100 + i}"})
    first = client.get("/v1/households?limit=3&offset=0", headers=asha.h).json()
    second = client.get("/v1/households?limit=3&offset=3", headers=asha.h).json()
    assert first["total"] == 7 and len(first["items"]) == 3 and len(second["items"]) == 3
    assert not {i["local_id"] for i in first["items"]} & {i["local_id"] for i in second["items"]}
    assert client.get("/v1/households?limit=0", headers=asha.h).status_code == 422
    assert client.get("/v1/households?limit=500", headers=asha.h).status_code == 422
