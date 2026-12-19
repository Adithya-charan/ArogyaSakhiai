from __future__ import annotations

from sqlalchemy import select

from app.models import Household, HouseholdUpdate, SyncConflict
from tests.conftest import household_payload, now_iso


def note(entity="SYN-1042", revision=2, base=1, data="BP 150/100", **extra):
    return {"entity_id": entity, "revision": revision, "base_revision": base, "data": data, "at": now_iso(), **extra}


def test_a_clean_chain_of_updates_has_no_conflict(client, asha, anm, db):
    assert asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0001", note(revision=1, base=0, data="first")))[0]["status"] == "APPLIED"
    assert anm.push(anm.op("HOUSEHOLD_UPDATE", "UPD-0002", note(revision=2, base=1, data="second")))[0]["status"] == "APPLIED"
    assert db.scalar(select(SyncConflict)) is None


def test_two_workers_editing_from_the_same_starting_point_conflict(client, asha, anm, db):
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0001", note(revision=1, base=0, data="base")))
    first = asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0002", note(revision=2, base=1, data="ASHA says 150/100")))[0]
    second = anm.push(anm.op("HOUSEHOLD_UPDATE", "UPD-0003", note(revision=2, base=1, data="ANM says 120/80")))[0]
    assert first["status"] == "APPLIED" and second["status"] == "CONFLICT" and second["conflict_id"].startswith("CF-")
    conflict = db.scalar(select(SyncConflict))
    assert {v["version_id"] for v in conflict.versions} == {"UPD-0002", "UPD-0003"} and not conflict.resolved
    statuses = {u.local_id: u.validation_status for u in db.scalars(select(HouseholdUpdate))}
    assert statuses == {"UPD-0001": "APPLIED", "UPD-0002": "APPLIED", "UPD-0003": "CONFLICT"}


def test_the_same_text_from_an_older_base_is_not_a_conflict(client, asha, anm, db):
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0001", note(revision=1, base=0, data="base")))
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0002", note(revision=2, base=1, data="same words")))
    assert anm.push(anm.op("HOUSEHOLD_UPDATE", "UPD-0003", note(revision=2, base=1, data="same words")))[0]["status"] == "APPLIED"


def test_both_workers_get_to_see_the_conflict_and_only_an_anm_resolves_it(client, asha, anm, db):
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0001", note(revision=1, base=0, data="base")))
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0002", note(revision=2, base=1, data="A")))
    conflict_id = anm.push(anm.op("HOUSEHOLD_UPDATE", "UPD-0003", note(revision=2, base=1, data="B")))[0]["conflict_id"]
    for who in (asha, anm):
        kinds = [c["entity_type"] for c in client.get("/v1/sync/pull", headers=who.h).json()["changes"]]
        assert "SYNC_CONFLICT" in kinds
    refused = asha.push(asha.op("CONFLICT_RESOLUTION", conflict_id, {"conflict_id": conflict_id, "chosen_version_id": "UPD-0002"}))[0]
    assert refused["status"] == "REJECTED" and "may not" in refused["message"]
    assert not db.scalar(select(SyncConflict)).resolved


def test_resolving_keeps_every_version(client, asha, anm, db):
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0001", note(revision=1, base=0, data="base")))
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0002", note(revision=2, base=1, data="A")))
    conflict_id = anm.push(anm.op("HOUSEHOLD_UPDATE", "UPD-0003", note(revision=2, base=1, data="B")))[0]["conflict_id"]
    done = anm.push(anm.op("CONFLICT_RESOLUTION", conflict_id, {"conflict_id": conflict_id, "chosen_version_id": "UPD-0003"}))[0]
    assert done["status"] == "APPLIED"
    conflict = db.scalar(select(SyncConflict))
    assert conflict.resolved and conflict.chosen_version_id == "UPD-0003" and len(conflict.versions) == 2
    statuses = {u.local_id: u.validation_status for u in db.scalars(select(HouseholdUpdate))}
    assert statuses["UPD-0003"] == "RESOLVED" and statuses["UPD-0002"] == "SUPERSEDED" and statuses["UPD-0001"] == "APPLIED"
    assert {u.data for u in db.scalars(select(HouseholdUpdate))} >= {"A", "B", "base"}   # nothing was deleted
    # the same answer twice is fine, a different answer is refused
    assert anm.push(anm.op("CONFLICT_RESOLUTION", conflict_id, {"conflict_id": conflict_id, "chosen_version_id": "UPD-0003"}))[0]["status"] == "DUPLICATE"
    other = anm.push(anm.op("CONFLICT_RESOLUTION", conflict_id, {"conflict_id": conflict_id, "chosen_version_id": "UPD-0002"}))[0]
    assert other["status"] == "REJECTED" and "already resolved" in other["message"]


def test_a_third_conflicting_version_joins_the_open_conflict(client, asha, anm, make_phone, db):
    third = make_phone("ASHA", "ASHA-02")
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0001", note(revision=1, base=0, data="base")))
    asha.push(asha.op("HOUSEHOLD_UPDATE", "UPD-0002", note(revision=2, base=1, data="A")))
    anm.push(anm.op("HOUSEHOLD_UPDATE", "UPD-0003", note(revision=2, base=1, data="B")))
    third.push(third.op("HOUSEHOLD_UPDATE", "UPD-0004", note(revision=2, base=1, data="C")))
    conflicts = db.scalars(select(SyncConflict)).all()
    assert len(conflicts) == 1 and {v["version_id"] for v in conflicts[0].versions} == {"UPD-0002", "UPD-0003", "UPD-0004"}


def test_stale_household_edit_is_held_for_an_anm_who_can_accept_it(client, asha, anm, db):
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload()))
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(total_members=5), base_revision=1))
    stale = asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(total_members=9), base_revision=1))[0]
    assert stale["status"] == "CONFLICT" and db.scalar(select(Household)).total_members == 5
    conflict = db.scalar(select(SyncConflict))
    client_version = next(v for v in conflict.versions if v["source"] == "CLIENT")["version_id"]
    done = anm.push(anm.op("CONFLICT_RESOLUTION", conflict.local_id, {"conflict_id": conflict.local_id, "chosen_version_id": client_version}))[0]
    assert done["status"] == "APPLIED"
    row = db.scalar(select(Household))
    db.refresh(row)
    assert row.total_members == 9 and row.revision == 3


def test_choosing_the_server_version_leaves_the_household_alone(client, asha, anm, db):
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload()))
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(total_members=5), base_revision=1))
    asha.push(asha.op("HOUSEHOLD", "SYN-H12", household_payload(total_members=9), base_revision=1))
    conflict = db.scalar(select(SyncConflict))
    server_version = next(v for v in conflict.versions if v["source"] == "SERVER")["version_id"]
    anm.push(anm.op("CONFLICT_RESOLUTION", conflict.local_id, {"conflict_id": conflict.local_id, "chosen_version_id": server_version}))
    row = db.scalar(select(Household))
    db.refresh(row)
    assert row.total_members == 5 and row.revision == 2


def test_unknown_conflict_or_version_is_refused(client, anm):
    assert anm.push(anm.op("CONFLICT_RESOLUTION", "CF-NOPE00", {"conflict_id": "CF-NOPE00", "chosen_version_id": "x"}))[0]["status"] == "REJECTED"
