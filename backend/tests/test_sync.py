from __future__ import annotations

from sqlalchemy import func, select

from app.models import ChangeLog, Household, HouseholdMember, Referral, SyncOperation
from tests.conftest import household_payload, now_iso, referral_payload

MEMBER = {"household_local_id": "SYN-H12", "full_name": "Synthetic Member", "age_years": 28, "gender": "FEMALE",
          "relationship_to_head": "WIFE", "clinical_tag": "ANC", "maternal_gestational_info": "34 weeks"}


def count(db, model) -> int:
    return db.scalar(select(func.count()).select_from(model)) or 0


def test_push_applies_in_order(client, asha, db):
    results = asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload()), asha.op("HOUSEHOLD_MEMBER", "SYN-M1", MEMBER))
    assert [r["status"] for r in results] == ["APPLIED", "APPLIED"] and all(r["revision"] == 1 for r in results)
    assert count(db, Household) == 1 and count(db, HouseholdMember) == 1


def test_a_repeated_operation_does_nothing_the_second_time(client, asha, db):
    op = asha.op("HOUSEHOLD", "SYN-H12", household_payload(), op_id="op-fixed-0001")
    first = asha.push(op)[0]
    second = asha.push(op)[0]
    assert first["status"] == "APPLIED" and second["status"] == "DUPLICATE" and second["revision"] == first["revision"]
    assert count(db, Household) == 1 and count(db, ChangeLog) == 1 and count(db, SyncOperation) == 1


def test_one_op_id_cannot_carry_different_content(client, asha, db):
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(), op_id="op-fixed-0002"))
    reply = asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(total_members=9), op_id="op-fixed-0002"))[0]
    assert reply["status"] == "REJECTED" and "different content" in reply["message"]
    assert db.scalar(select(Household)).total_members == 4


def test_a_bad_operation_does_not_hold_back_the_others(client, asha, db):
    results = asha.push(
        asha.op("HOUSEHOLD", "SYN-H1", household_payload()),
        asha.op("HOUSEHOLD", "SYN-H2", household_payload(is_synthetic=False)),
        asha.op("HOUSEHOLD", "SYN-H3", {"head_name": ""}),
        asha.op("HOUSEHOLD", "SYN-H4", household_payload(total_members=2)),
    )
    assert [r["status"] for r in results] == ["APPLIED", "REJECTED", "REJECTED", "APPLIED"]
    assert "synthetic" in results[1]["message"] and "head_name" in results[2]["message"]
    assert {h.local_id for h in db.scalars(select(Household))} == {"SYN-H1", "SYN-H4"}


def test_rejection_messages_do_not_echo_values(client, asha):
    result = asha.push(asha.op("HOUSEHOLD", "SYN-H1", {"head_name": "Real Person Name", "total_members": "many"}))[0]
    assert result["status"] == "REJECTED" and "Real Person Name" not in result["message"]


def test_a_member_sent_before_its_household_waits_and_succeeds_on_retry(client, asha, db):
    member = asha.op("HOUSEHOLD_MEMBER", "SYN-M1", MEMBER, op_id="op-member-0001")
    waiting = asha.push(member)[0]
    assert waiting["status"] == "DEFERRED" and count(db, HouseholdMember) == 0
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload()))
    retried = asha.push(member)[0]
    assert retried["status"] == "APPLIED" and count(db, HouseholdMember) == 1
    assert asha.push(member)[0]["status"] == "DUPLICATE"


def test_a_status_change_that_arrives_before_the_referral_waits(client, asha, anm, db):
    ack = anm.op("REFERRAL_STATUS", "REF-AB12CD34EF", {"status": "ACKNOWLEDGED", "at": now_iso()}, op_id="op-ack-000001")
    assert anm.push(ack)[0]["status"] == "DEFERRED"
    asha.push(asha.op("REFERRAL", "REF-AB12CD34EF", referral_payload()))
    assert anm.push(ack)[0]["status"] == "APPLIED"
    assert db.scalar(select(Referral)).status == "ACKNOWLEDGED"


def test_the_whole_batch_is_limited(client, asha):
    ops = [asha.op("HOUSEHOLD", f"SYN-H{i:03d}", household_payload()) for i in range(101)]
    assert client.post("/v1/sync/push", headers=asha.h, json={"operations": ops}).status_code == 413
    assert client.post("/v1/sync/push", headers=asha.h, json={"operations": []}).status_code == 422


def test_pull_hands_a_second_phone_what_the_first_pushed(client, make_phone, asha):
    second = make_phone("ASHA", "ASHA-02")
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload()), asha.op("HOUSEHOLD_MEMBER", "SYN-M1", MEMBER))
    page = client.get("/v1/sync/pull?cursor=0", headers=second.h).json()
    assert [c["entity_type"] for c in page["changes"]] == ["HOUSEHOLD", "HOUSEHOLD_MEMBER"]
    assert page["changes"][0]["data"]["head_name"] == "Synthetic Head One" and page["has_more"] is False
    nothing_new = client.get(f"/v1/sync/pull?cursor={page['cursor']}", headers=second.h).json()
    assert nothing_new["changes"] == [] and nothing_new["cursor"] == page["cursor"]


def test_pull_pages_and_keeps_the_cursor_moving(client, asha):
    for i in range(5):
        asha.push(asha.op("HOUSEHOLD", f"SYN-H{i:03d}", household_payload(total_members=i)))
    seen, cursor, pages = [], 0, 0
    while True:
        page = client.get(f"/v1/sync/pull?cursor={cursor}&limit=2", headers=asha.h).json()
        seen += [c["entity_id"] for c in page["changes"]]
        cursor, pages = page["cursor"], pages + 1
        if not page["has_more"]:
            break
    assert seen == [f"SYN-H{i:03d}" for i in range(5)] and pages == 3


def test_several_changes_to_one_record_arrive_as_its_latest_state(client, asha, make_phone):
    other = make_phone("ASHA", "ASHA-02")
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload()))
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(total_members=6), base_revision=1))
    changes = client.get("/v1/sync/pull?cursor=0", headers=other.h).json()["changes"]
    assert len(changes) == 1 and changes[0]["revision"] == 2 and changes[0]["data"]["total_members"] == 6


def test_referrals_are_only_pulled_by_their_two_parties(client, make_phone, asha, anm):
    stranger = make_phone("ANM", "ANM-02")
    asha.push(asha.op("REFERRAL", "REF-AB12CD34EF", referral_payload()))
    assert [c["entity_type"] for c in client.get("/v1/sync/pull", headers=anm.h).json()["changes"]] == ["REFERRAL"]
    assert [c["entity_type"] for c in client.get("/v1/sync/pull", headers=asha.h).json()["changes"]] == ["REFERRAL"]
    hidden = client.get("/v1/sync/pull", headers=stranger.h).json()
    assert hidden["changes"] == [] and hidden["cursor"] > 0   # the cursor still moves, so the entry is not rescanned


def test_the_receiving_phone_confirms_delivery(client, asha, anm, db):
    asha.push(asha.op("REFERRAL", "REF-AB12CD34EF", referral_payload()))
    pulled = client.get("/v1/sync/pull", headers=anm.h).json()
    assert pulled["changes"][0]["data"]["status"] == "TRANSFERRING"
    ack = client.post("/v1/sync/acknowledge", headers=anm.h, json={
        "cursor": pulled["cursor"], "received": [{"entity_type": "REFERRAL", "entity_id": "REF-AB12CD34EF", "revision": 1}]})
    assert ack.json() == {"acknowledged": 1, "delivered": ["REF-AB12CD34EF"]}
    assert db.scalar(select(Referral)).status == "DELIVERED"
    again = client.post("/v1/sync/acknowledge", headers=anm.h, json={
        "cursor": pulled["cursor"], "received": [{"entity_type": "REFERRAL", "entity_id": "REF-AB12CD34EF", "revision": 1}]})
    assert again.json()["delivered"] == []
    # the sender's next pull shows the new status
    sender_view = client.get("/v1/sync/pull?cursor=0", headers=asha.h).json()["changes"][-1]
    assert sender_view["data"]["status"] == "DELIVERED" and sender_view["revision"] == 2


def test_only_the_recipient_can_confirm_delivery(client, asha, anm, db):
    asha.push(asha.op("REFERRAL", "REF-AB12CD34EF", referral_payload()))
    reply = client.post("/v1/sync/acknowledge", headers=asha.h, json={
        "cursor": 1, "received": [{"entity_type": "REFERRAL", "entity_id": "REF-AB12CD34EF", "revision": 1}]})
    assert reply.json()["delivered"] == [] and db.scalar(select(Referral)).status == "TRANSFERRING"


def test_a_referral_that_also_came_by_wifi_is_not_duplicated(client, asha, anm, db):
    """The phones keep the same referral id on both paths, so a cloud copy and a Wi-Fi copy are one referral."""
    asha.push(asha.op("REFERRAL", "REF-AB12CD34EF", referral_payload(), op_id="op-from-queue-1"))
    resent = asha.push(asha.op("REFERRAL", "REF-AB12CD34EF", referral_payload(), op_id="op-from-queue-2"))[0]
    assert resent["status"] == "DUPLICATE" and count(db, Referral) == 1
