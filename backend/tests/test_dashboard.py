"""ANM dashboard API and page. Synthetic data only."""
from __future__ import annotations

from tests.conftest import ADMIN
from tests.test_shifts import MEMBER, do_import, hub, ops_for, package  # noqa: F401  (hub is a fixture)


def get(client, path, **kw):
    return client.get(path, headers=ADMIN, **kw)


def seeded(client, asha, anm, hub):
    assert do_import(client, anm, package(asha, hub, ops_for(asha))).status_code == 200


def test_dashboard_needs_the_admin_key(client, org):
    assert client.get("/v1/dashboard/summary", params={"org": "ORG-ONE"}).status_code == 401
    assert client.get("/v1/dashboard/summary", params={"org": "ORG-ONE"}, headers={"X-Admin-Key": "wrong"}).status_code == 401
    assert get(client, "/v1/dashboard/summary", params={"org": "NOPE"}).status_code == 404


def test_the_page_is_served_with_safe_headers(client):
    r = client.get("/dashboard")
    assert r.status_code == 200 and "AarogyaMitra" in r.text
    assert r.headers["cache-control"] == "no-store" and "default-src 'none'" in r.headers["content-security-policy"]


def test_summary_counts_come_from_the_database(client, asha, anm, hub):
    seeded(client, asha, anm, hub)
    s = get(client, "/v1/dashboard/summary", params={"org": "ORG-ONE"}).json()
    assert s["workers"]["asha"] == 1 and s["workers"]["anm"] == 1 and s["workers"]["devices"] == 2
    assert s["records"]["households"] == 1 and s["records"]["members"] == 1
    assert s["submissions"]["total"] == 1 and s["submissions"]["accepted"] == 1 and s["submissions"]["pending_review"] == 1


def test_review_records_a_note_and_an_audit_entry(client, asha, anm, hub):
    seeded(client, asha, anm, hub)
    sid = get(client, "/v1/dashboard/submissions", params={"org": "ORG-ONE"}).json()["submissions"][0]["id"]
    r = client.post(f"/v1/dashboard/submissions/{sid}/review", headers=ADMIN, params={"org": "ORG-ONE"}, json={"note": "checked with ASHA"})
    assert r.status_code == 200
    row = get(client, "/v1/dashboard/submissions", params={"org": "ORG-ONE", "review": "REVIEWED"}).json()["submissions"][0]
    assert row["note"] == "checked with ASHA" and row["reviewed_at"]
    actions = [a["action"] for a in get(client, "/v1/dashboard/audit", params={"org": "ORG-ONE"}).json()["audit"]]
    assert "SHIFT_REVIEW" in actions


def test_disabling_an_asha_stops_her_phone_signing_in(client, asha, anm, hub):
    assert client.get("/v1/workers/me", headers=asha.h).status_code == 200
    r = client.post("/v1/dashboard/workers/ASHA-01", headers=ADMIN, params={"org": "ORG-ONE"}, json={"action": "disable"})
    assert r.status_code == 200 and r.json()["status"] == "DISABLED"
    assert client.get("/v1/workers/me", headers=asha.h).status_code in (401, 403)
    assert client.post("/v1/dashboard/workers/ASHA-01", headers=ADMIN, params={"org": "ORG-ONE"}, json={"action": "delete"}).status_code == 422


def test_another_mandal_sees_nothing(client, asha, anm, hub):
    seeded(client, asha, anm, hub)
    client.post("/v1/admin/organisations", headers=ADMIN, json={"code": "ORG-TWO", "name": "Other mandal (synthetic)"})
    s = get(client, "/v1/dashboard/summary", params={"org": "ORG-TWO"}).json()
    assert s["records"]["households"] == 0 and s["submissions"]["total"] == 0
    assert get(client, "/v1/dashboard/submissions", params={"org": "ORG-TWO"}).json()["submissions"] == []
    assert get(client, "/v1/dashboard/workers", params={"org": "ORG-TWO"}).json()["workers"] == []


def test_signed_review_receipt_reaches_only_its_owner(client, asha, anm, hub, make_phone):
    from app.services.shift_package import verify_acknowledgement
    seeded(client, asha, anm, hub)
    pid = get(client, "/v1/dashboard/submissions", params={"org": "ORG-ONE"}).json()["submissions"][0]
    r0 = client.get(f"/v1/shifts/receipt/{pid['package_id']}", headers=asha.h).json()
    assert r0["review_status"] == "PENDING" and verify_acknowledgement(r0, hub)
    client.post(f"/v1/dashboard/submissions/{pid['id']}/review", headers=ADMIN, params={"org": "ORG-ONE"}, json={"note": "seen"})
    r1 = client.get(f"/v1/shifts/receipt/{pid['package_id']}", headers=asha.h).json()
    assert r1["review_status"] == "REVIEWED" and r1["note"] == "seen" and verify_acknowledgement(r1, hub)
    r1["note"] = "forged"
    assert not verify_acknowledgement(r1, hub)
    other = make_phone("ASHA", "ASHA-02")
    assert client.get(f"/v1/shifts/receipt/{pid['package_id']}", headers=other.h).status_code == 404
