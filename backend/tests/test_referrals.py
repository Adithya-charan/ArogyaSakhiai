from __future__ import annotations

from sqlalchemy import func, select

from app.models import Referral, ReferralEvent
from tests.conftest import referral_payload

BODY = {"local_id": "REF-AB12CD34EF", **referral_payload()}


def test_asha_creates_and_anm_sees_it_in_the_inbox(client, asha, anm):
    created = client.post("/v1/referrals", headers=asha.h, json=BODY)
    assert created.status_code == 201
    ref = created.json()["referral"]
    assert ref["status"] == "TRANSFERRING" and ref["creator_worker_code"] == "ASHA-01" and ref["recipient_worker_code"] == "ANM-01"
    assert ref["events"][0]["kind"] == "CREATED"
    inbox = client.get("/v1/referrals?box=inbox", headers=anm.h).json()
    assert inbox["total"] == 1 and inbox["items"][0]["local_id"] == "REF-AB12CD34EF"
    assert client.get("/v1/referrals?box=inbox", headers=asha.h).json()["total"] == 0
    assert client.get("/v1/referrals?box=sent", headers=asha.h).json()["total"] == 1


def test_the_same_referral_is_never_stored_twice(client, asha, anm, db):
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    again = client.post("/v1/referrals", headers=asha.h, json=BODY)
    assert again.status_code == 200 and again.json()["outcome"] == "DUPLICATE"
    assert db.scalar(select(func.count()).select_from(Referral)) == 1
    assert db.scalar(select(func.count()).select_from(ReferralEvent)) == 1


def test_acknowledge_then_review_keeps_the_history(client, asha, anm):
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    ack = client.patch("/v1/referrals/REF-AB12CD34EF", headers=anm.h, json={"status": "ACKNOWLEDGED"})
    assert ack.status_code == 200 and ack.json()["referral"]["status"] == "ACKNOWLEDGED"
    rev = client.patch("/v1/referrals/REF-AB12CD34EF", headers=anm.h, json={"status": "REVIEWED"})
    assert rev.json()["referral"]["status"] == "REVIEWED"
    history = [(e["kind"], e["status"]) for e in client.get("/v1/referrals/REF-AB12CD34EF", headers=asha.h).json()["events"]]
    assert history == [("CREATED", "TRANSFERRING"), ("STATUS", "DELIVERED"), ("STATUS", "ACKNOWLEDGED"), ("STATUS", "REVIEWED")]


def test_repeating_a_step_is_harmless_and_never_goes_backwards(client, asha, anm):
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    client.patch("/v1/referrals/REF-AB12CD34EF", headers=anm.h, json={"status": "ACKNOWLEDGED"})
    client.patch("/v1/referrals/REF-AB12CD34EF", headers=anm.h, json={"status": "REVIEWED"})
    again = client.patch("/v1/referrals/REF-AB12CD34EF", headers=anm.h, json={"status": "ACKNOWLEDGED"})
    assert again.status_code == 200 and again.json()["outcome"] == "DUPLICATE" and again.json()["referral"]["status"] == "REVIEWED"


def test_review_before_acknowledge_is_refused(client, asha, anm):
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    reply = client.patch("/v1/referrals/REF-AB12CD34EF", headers=anm.h, json={"status": "REVIEWED"})
    assert reply.status_code == 409 and "acknowledge" in reply.json()["detail"]
    assert client.get("/v1/referrals/REF-AB12CD34EF", headers=anm.h).json()["status"] == "TRANSFERRING"


def test_roles_are_enforced(client, asha, anm):
    assert client.post("/v1/referrals", headers=anm.h, json=BODY).status_code == 403          # an ANM does not create referrals
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    assert client.patch("/v1/referrals/REF-AB12CD34EF", headers=asha.h, json={"status": "ACKNOWLEDGED"}).status_code == 403


def test_only_the_two_parties_can_see_a_referral(client, make_phone, asha, anm):
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    other_asha, other_anm = make_phone("ASHA", "ASHA-02"), make_phone("ANM", "ANM-02")
    for stranger in (other_asha, other_anm):
        assert client.get("/v1/referrals/REF-AB12CD34EF", headers=stranger.h).status_code == 404
        assert client.get("/v1/referrals", headers=stranger.h).json()["total"] == 0
    assert client.patch("/v1/referrals/REF-AB12CD34EF", headers=other_anm.h, json={"status": "ACKNOWLEDGED"}).status_code == 404


def test_the_recipient_must_exist_and_be_an_anm(client, asha, anm, make_phone):
    assert client.post("/v1/referrals", headers=asha.h, json={**BODY, "recipient_worker_code": "ANM-99"}).status_code == 422
    make_phone("ASHA", "ASHA-02")
    assert client.post("/v1/referrals", headers=asha.h, json={**BODY, "recipient_worker_code": "ASHA-02"}).status_code == 422


def test_follow_ups_are_recorded_once(client, asha, anm):
    client.post("/v1/referrals", headers=asha.h, json=BODY)
    body = {"event_id": "FU-1A2B3C", "action": "REACHED_FACILITY"}
    first = client.post("/v1/referrals/REF-AB12CD34EF/follow-ups", headers=anm.h, json=body)
    again = client.post("/v1/referrals/REF-AB12CD34EF/follow-ups", headers=anm.h, json=body)
    assert first.status_code == 201 and first.json()["outcome"] == "APPLIED" and again.json()["outcome"] == "DUPLICATE"
    events = client.get("/v1/referrals/REF-AB12CD34EF", headers=asha.h).json()["events"]
    assert [e["action"] for e in events if e["kind"] == "FOLLOW_UP"] == ["REACHED_FACILITY"]
    assert client.post("/v1/referrals/REF-AB12CD34EF/follow-ups", headers=anm.h, json={"event_id": "FU-2", "action": "FLEW_TO_MARS"}).status_code == 422


def test_free_text_and_bad_sections_are_limited(client, asha, anm):
    assert client.post("/v1/referrals", headers=asha.h, json={**BODY, "reason": "x" * 401}).status_code == 422
    assert client.post("/v1/referrals", headers=asha.h, json={**BODY, "protocol_section": "not-a-section"}).status_code == 422
    assert client.post("/v1/referrals", headers=asha.h, json={**BODY, "created_at": "2026-10-26T09:00:00"}).status_code == 422   # no timezone


def test_listing_filters_by_status_and_pages(client, asha, anm):
    for i in range(4):
        client.post("/v1/referrals", headers=asha.h, json={**BODY, "local_id": f"REF-0000000{i}"})
    client.patch("/v1/referrals/REF-00000000", headers=anm.h, json={"status": "ACKNOWLEDGED"})
    assert client.get("/v1/referrals?status=ACKNOWLEDGED", headers=anm.h).json()["total"] == 1
    assert client.get("/v1/referrals?status=TRANSFERRING&limit=2", headers=anm.h).json()["total"] == 3
    assert len(client.get("/v1/referrals?limit=2", headers=anm.h).json()["items"]) == 2
