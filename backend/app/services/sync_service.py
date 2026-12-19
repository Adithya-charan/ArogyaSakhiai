"""Applying operations pushed by phones.

Every operation carries a client-generated `op_id`. The first time it is seen it is applied inside a savepoint and its
outcome is recorded in `sync_operations`; seeing it again returns that recorded outcome and changes nothing, so a retry
after a dropped connection can never create a duplicate. Concurrent edits are never resolved by last-writer-wins: the
second version is kept next to the first in `sync_conflicts` until an ANM chooses.
"""
from __future__ import annotations

import hashlib
import json
import secrets
from dataclasses import dataclass
from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import ValidationError
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.core.security import Permission, Principal, can
from app.database.base import utcnow
from app.models import (
    Appointment,
    Visit,
    ChangeLog,
    EmergencyEvent,
    Household,
    HouseholdMember,
    HouseholdUpdate,
    Referral,
    ReferralEvent,
    SyncConflict,
    SyncOperation,
    Worker,
)
from app.schemas.sync import (
    PAYLOADS,
    AppointmentPayload,
    VisitPayload,
    ConflictResolutionPayload,
    EmergencyPayload,
    FollowUpPayload,
    HouseholdPayload,
    HouseholdUpdatePayload,
    MemberPayload,
    OpResult,
    ReferralPayload,
    ReferralStatusPayload,
    SyncOp,
)
from app.services.snapshots import iso
from app.services.referral_flow import TransitionError, plan_transition


class OpRejected(Exception):
    """The operation can never succeed as sent (bad content, not allowed). `http` is the status a REST caller gets."""

    def __init__(self, message: str, http: int = 422):
        super().__init__(message)
        self.http = http


class OpDeferred(Exception):
    """Something this operation depends on has not reached the server yet; the phone should retry later."""


@dataclass
class Outcome:
    status: str                      # APPLIED | DUPLICATE | CONFLICT | REJECTED | DEFERRED
    revision: int | None = None
    message: str | None = None
    conflict_id: str | None = None
    http: int = 200


def _log(db: Session, org_id: UUID, entity_type: str, local_id: str, revision: int) -> None:
    db.add(ChangeLog(org_id=org_id, entity_type=entity_type, entity_id=local_id, revision=revision))


def _require(who: Principal, permission: Permission, what: str) -> None:
    if not can(who.role, permission):
        raise OpRejected(f"a {who.role.value} may not {what}", http=403)


def _require_edit(who: Principal, owner_worker_id: UUID) -> None:
    if owner_worker_id != who.worker_id and not can(who.role, Permission.EDIT_OTHERS_RECORDS):
        raise OpRejected("not permitted to change another worker's record", http=403)
    if not can(who.role, Permission.EDIT_OWN_RECORDS):
        raise OpRejected("not permitted to change records", http=403)


def _payload_hash(op: SyncOp) -> str:
    body = json.dumps({"t": op.entity_type, "e": op.entity_id, "b": op.base_revision, "p": op.payload}, sort_keys=True, separators=(",", ":"), default=str)
    return hashlib.sha256(body.encode()).hexdigest()


def _new_conflict_id() -> str:
    return "CF-" + secrets.token_hex(5).upper()


def _open_conflict(db: Session, who: Principal, entity_type: str, entity_id: str, versions: list[dict[str, Any]]) -> SyncConflict:
    """Records the disagreeing versions. If a conflict is already open for the entity, the new version joins it."""
    row = db.scalar(select(SyncConflict).where(
        SyncConflict.org_id == who.org_id, SyncConflict.entity_type == entity_type,
        SyncConflict.entity_id == entity_id, SyncConflict.resolved.is_(False)))
    if row is None:
        row = SyncConflict(org_id=who.org_id, local_id=_new_conflict_id(), entity_type=entity_type, entity_id=entity_id, versions=versions)
        db.add(row)
    else:
        known = {v["version_id"] for v in row.versions}
        row.versions = list(row.versions) + [v for v in versions if v["version_id"] not in known]
        row.revision += 1
    db.flush()
    _log(db, who.org_id, "SYNC_CONFLICT", row.local_id, row.revision)
    return row


# ---- households and members ---------------------------------------------------------------------------------------

_HOUSEHOLD_FIELDS = ("head_name", "hamlet_or_ward", "landmark", "risk_level", "has_pregnant_member", "has_infant_member",
                     "total_members", "last_visited_at", "notes", "is_synthetic")
_MEMBER_FIELDS = ("full_name", "age_years", "age_months", "gender", "relationship_to_head", "clinical_tag", "next_due_label", "notes",
                  "blood_group", "chronic_conditions", "allergies", "maternal_gestational_info", "immunisation_history", "last_vitals_summary")


def _jsonable(value: Any) -> Any:
    return iso(value) if isinstance(value, datetime) else value


def _fields(row: Any, names: tuple[str, ...]) -> dict[str, Any]:
    return {n: _jsonable(getattr(row, n)) for n in names}


def _incoming(payload: Any, names: tuple[str, ...]) -> dict[str, Any]:
    return {n: _jsonable(getattr(payload, n)) for n in names}


def _upsert(db: Session, who: Principal, op: SyncOp, model: type, entity_type: str, names: tuple[str, ...], payload: Any, extra: dict[str, Any]) -> Outcome:
    row = db.scalar(select(model).where(model.org_id == who.org_id, model.local_id == op.entity_id))
    wanted = _incoming(payload, names)
    if row is None:
        row = model(org_id=who.org_id, local_id=op.entity_id, owner_worker_id=who.worker_id, **{n: getattr(payload, n) for n in names}, **extra)
        db.add(row)
        db.flush()
        _log(db, who.org_id, entity_type, op.entity_id, row.revision)
        return Outcome("APPLIED", row.revision, http=201)
    _require_edit(who, row.owner_worker_id)
    current = _fields(row, names)
    if current == wanted:
        return Outcome("DUPLICATE", row.revision, "already up to date")
    if op.base_revision != row.revision:
        # The phone edited an older copy. Keep both; the owner's data is untouched until an ANM chooses.
        stamp = iso(utcnow())
        versions = [
            {"version_id": f"server-r{row.revision}", "source": "SERVER", "revision": row.revision, "data": current, "at": iso(row.updated_at)},
            {"version_id": op.op_id, "source": "CLIENT", "worker_code": who.worker_code, "base_revision": op.base_revision, "data": wanted, "at": stamp},
        ]
        conflict = _open_conflict(db, who, entity_type, op.entity_id, versions)
        return Outcome("CONFLICT", row.revision, "the record changed since this edit was based on it", conflict.local_id, http=409)
    for n in names:
        setattr(row, n, getattr(payload, n))
    row.revision += 1
    db.flush()
    _log(db, who.org_id, entity_type, op.entity_id, row.revision)
    return Outcome("APPLIED", row.revision)


def _household(db: Session, who: Principal, op: SyncOp, p: HouseholdPayload) -> Outcome:
    if not p.is_synthetic:
        raise OpRejected("only synthetic records are accepted in this prototype")
    return _upsert(db, who, op, Household, "HOUSEHOLD", _HOUSEHOLD_FIELDS, p, {})


def _member(db: Session, who: Principal, op: SyncOp, p: MemberPayload) -> Outcome:
    parent = db.scalar(select(Household).where(Household.org_id == who.org_id, Household.local_id == p.household_local_id))
    if parent is None:
        raise OpDeferred("the household is not on the server yet")
    return _upsert(db, who, op, HouseholdMember, "HOUSEHOLD_MEMBER", _MEMBER_FIELDS, p,
                   {"household_id": parent.id, "household_local_id": p.household_local_id})


_VISIT_FIELDS = ("household_local_id", "member_name", "visit_type", "priority", "visit_status", "scheduled_date_label", "reason_summary",
                 "clinical_notes", "recorded_bp", "recorded_temp_c", "completed_at")
_APPOINTMENT_FIELDS = ("household_local_id", "beneficiary_name", "category", "title", "due_date_label", "location_label", "is_completed", "notes")


def _visit(db: Session, who: Principal, op: SyncOp, p: VisitPayload) -> Outcome:
    if db.scalar(select(Household.id).where(Household.org_id == who.org_id, Household.local_id == p.household_local_id)) is None:
        raise OpDeferred("the household is not on the server yet")
    return _upsert(db, who, op, Visit, "VISIT", _VISIT_FIELDS, p, {})


def _appointment(db: Session, who: Principal, op: SyncOp, p: AppointmentPayload) -> Outcome:
    if db.scalar(select(Household.id).where(Household.org_id == who.org_id, Household.local_id == p.household_local_id)) is None:
        raise OpDeferred("the household is not on the server yet")
    return _upsert(db, who, op, Appointment, "APPOINTMENT", _APPOINTMENT_FIELDS, p, {})


# ---- referrals ----------------------------------------------------------------------------------------------------

def _referral(db: Session, who: Principal, local_id: str) -> Referral | None:
    return db.scalar(select(Referral).where(Referral.org_id == who.org_id, Referral.local_id == local_id))


def _referral_create(db: Session, who: Principal, op: SyncOp, p: ReferralPayload) -> Outcome:
    _require(who, Permission.CREATE_REFERRAL, "create referrals")
    existing = _referral(db, who, op.entity_id)
    if existing is not None:
        if existing.creator_worker_id != who.worker_id:
            raise OpRejected("this referral id is already used by another worker", http=409)
        return Outcome("DUPLICATE", existing.revision, "the referral is already on the server")
    recipient = db.scalar(select(Worker).where(Worker.org_id == who.org_id, Worker.worker_code == p.recipient_worker_code, Worker.status == "ACTIVE"))
    if recipient is None:
        raise OpRejected("unknown recipient")
    if recipient.role != "ANM":
        raise OpRejected("a referral goes to an ANM")
    row = Referral(org_id=who.org_id, local_id=op.entity_id, member_ref=p.member_ref, reason=p.reason, protocol_section=p.protocol_section,
                   urgent=p.urgent, creator_worker_id=who.worker_id, recipient_worker_id=recipient.id, status="TRANSFERRING")
    db.add(row)
    db.flush()
    db.add(ReferralEvent(org_id=who.org_id, referral_id=row.id, kind="CREATED", status="TRANSFERRING", actor_worker_id=who.worker_id,
                         occurred_at=p.created_at, op_id=op.op_id))
    db.flush()
    _log(db, who.org_id, "REFERRAL", op.entity_id, row.revision)
    return Outcome("APPLIED", row.revision, http=201)


def advance_referral(db: Session, who: Principal, referral: Referral, target: str, at: datetime, op_id: str | None) -> Outcome:
    """Moves a referral forward, recording each step. Already at or beyond the target is a harmless repeat."""
    if who.worker_id != referral.recipient_worker_id:
        raise OpRejected("only the receiving ANM can change this status", http=403)
    if target in ("ACKNOWLEDGED", "DELIVERED"):
        _require(who, Permission.ACK_REFERRAL, "acknowledge referrals")
    if target == "REVIEWED":
        _require(who, Permission.REVIEW_REFERRAL, "review referrals")
    try:
        steps = plan_transition(referral.status, target)
    except TransitionError as exc:
        raise OpRejected(str(exc), http=409) from exc
    if not steps:
        return Outcome("DUPLICATE", referral.revision, f"already {referral.status}")
    for step in steps:
        db.add(ReferralEvent(org_id=who.org_id, referral_id=referral.id, kind="STATUS", status=step, actor_worker_id=who.worker_id,
                             occurred_at=at, op_id=op_id))
    referral.status = steps[-1]
    referral.revision += 1
    db.flush()
    _log(db, who.org_id, "REFERRAL", referral.local_id, referral.revision)
    return Outcome("APPLIED", referral.revision)


def _referral_status(db: Session, who: Principal, op: SyncOp, p: ReferralStatusPayload) -> Outcome:
    row = _referral(db, who, op.entity_id)
    if row is None:
        raise OpDeferred("the referral is not on the server yet")
    return advance_referral(db, who, row, p.status, p.at, op.op_id)


def _follow_up(db: Session, who: Principal, op: SyncOp, p: FollowUpPayload) -> Outcome:
    row = _referral(db, who, op.entity_id)
    if row is None:
        raise OpDeferred("the referral is not on the server yet")
    if who.worker_id not in (row.creator_worker_id, row.recipient_worker_id):
        raise OpRejected("not a party to this referral", http=403)
    seen = db.scalar(select(ReferralEvent).where(ReferralEvent.referral_id == row.id, ReferralEvent.local_event_id == p.event_id))
    if seen is not None:
        return Outcome("DUPLICATE", row.revision, "follow-up already recorded")
    db.add(ReferralEvent(org_id=who.org_id, referral_id=row.id, local_event_id=p.event_id, kind="FOLLOW_UP", action=p.action,
                         actor_worker_id=who.worker_id, occurred_at=p.at, op_id=op.op_id))
    row.revision += 1
    db.flush()
    _log(db, who.org_id, "REFERRAL", row.local_id, row.revision)
    return Outcome("APPLIED", row.revision)


# ---- household update notes (revision chain, as on the phones) -----------------------------------------------------

def _update_version(row: HouseholdUpdate, worker_code: str | None) -> dict[str, Any]:
    return {"version_id": row.local_id, "source": "UPDATE", "worker_code": worker_code, "revision": row.revision,
            "base_revision": row.base_revision, "data": row.data, "at": iso(row.occurred_at)}


def _household_update(db: Session, who: Principal, op: SyncOp, p: HouseholdUpdatePayload) -> Outcome:
    _require(who, Permission.SEND_HOUSEHOLD_UPDATE, "send household updates")
    if db.scalar(select(HouseholdUpdate).where(HouseholdUpdate.org_id == who.org_id, HouseholdUpdate.local_id == op.entity_id)) is not None:
        return Outcome("DUPLICATE", p.revision, "update already recorded")
    chain = db.scalars(select(HouseholdUpdate).where(
        HouseholdUpdate.org_id == who.org_id, HouseholdUpdate.entity_id == p.entity_id,
        HouseholdUpdate.validation_status.in_(("APPLIED", "RESOLVED")))).all()
    head = max(chain, key=lambda r: r.revision, default=None)
    clash = head is not None and p.base_revision < head.revision and p.data != head.data
    row = HouseholdUpdate(org_id=who.org_id, local_id=op.entity_id, entity_id=p.entity_id, sender_worker_id=who.worker_id,
                          revision=p.revision, base_revision=p.base_revision, kind=p.kind, data=p.data, provenance=p.provenance,
                          validation_status="CONFLICT" if clash else "APPLIED", occurred_at=p.at)
    db.add(row)
    db.flush()
    _log(db, who.org_id, "HOUSEHOLD_UPDATE", op.entity_id, row.revision)
    if not clash:
        return Outcome("APPLIED", row.revision, http=201)
    head_sender = db.get(Worker, head.sender_worker_id)
    conflict = _open_conflict(db, who, "HOUSEHOLD_UPDATE", p.entity_id,
                              [_update_version(head, head_sender.worker_code if head_sender else None), _update_version(row, who.worker_code)])
    return Outcome("CONFLICT", row.revision, "two workers changed this record from the same starting point", conflict.local_id, http=409)


def _resolve(db: Session, who: Principal, op: SyncOp, p: ConflictResolutionPayload) -> Outcome:
    _require(who, Permission.REVIEW_CONFLICT, "resolve conflicts")
    conflict = db.scalar(select(SyncConflict).where(SyncConflict.org_id == who.org_id, SyncConflict.local_id == p.conflict_id))
    if conflict is None:
        raise OpRejected("unknown conflict", http=404)
    if conflict.resolved:
        if conflict.chosen_version_id == p.chosen_version_id:
            return Outcome("DUPLICATE", conflict.revision, "already resolved this way")
        raise OpRejected("this conflict was already resolved differently", http=409)
    chosen = next((v for v in conflict.versions if v["version_id"] == p.chosen_version_id), None)
    if chosen is None:
        raise OpRejected("that version is not part of this conflict")

    if conflict.entity_type == "HOUSEHOLD_UPDATE":
        for version in conflict.versions:
            row = db.scalar(select(HouseholdUpdate).where(HouseholdUpdate.org_id == who.org_id, HouseholdUpdate.local_id == version["version_id"]))
            if row is not None:
                row.validation_status = "RESOLVED" if version["version_id"] == p.chosen_version_id else "SUPERSEDED"
                _log(db, who.org_id, "HOUSEHOLD_UPDATE", row.local_id, row.revision)
    elif chosen.get("source") == "CLIENT":
        model, names = (Household, _HOUSEHOLD_FIELDS) if conflict.entity_type == "HOUSEHOLD" else (HouseholdMember, _MEMBER_FIELDS)
        entity = db.scalar(select(model).where(model.org_id == who.org_id, model.local_id == conflict.entity_id))
        if entity is not None:
            for n in names:
                value = chosen["data"].get(n)
                if n == "last_visited_at" and isinstance(value, str):
                    value = datetime.fromisoformat(value.replace("Z", "+00:00"))
                setattr(entity, n, value)
            entity.revision += 1
            db.flush()
            _log(db, who.org_id, conflict.entity_type, entity.local_id, entity.revision)

    conflict.resolved = True
    conflict.resolved_by_worker_id = who.worker_id
    conflict.chosen_version_id = p.chosen_version_id
    conflict.resolved_at = utcnow()
    conflict.revision += 1
    db.flush()
    _log(db, who.org_id, "SYNC_CONFLICT", conflict.local_id, conflict.revision)
    return Outcome("APPLIED", conflict.revision)


# ---- emergencies --------------------------------------------------------------------------------------------------

def _emergency(db: Session, who: Principal, op: SyncOp, p: EmergencyPayload) -> Outcome:
    _require(who, Permission.RAISE_EMERGENCY, "raise emergencies")
    existing = db.scalar(select(EmergencyEvent).where(EmergencyEvent.org_id == who.org_id, EmergencyEvent.local_id == op.entity_id))
    if existing is not None:
        return Outcome("DUPLICATE", existing.revision, "emergency already recorded")
    row = EmergencyEvent(org_id=who.org_id, local_id=op.entity_id, worker_id=who.worker_id, household_ref=p.household_ref,
                         section_ids=list(p.section_ids), trigger=p.trigger, language=p.language, occurred_at=p.at)
    db.add(row)
    db.flush()
    _log(db, who.org_id, "EMERGENCY", op.entity_id, row.revision)
    return Outcome("APPLIED", row.revision, http=201)


HANDLERS = {
    "HOUSEHOLD": _household,
    "HOUSEHOLD_MEMBER": _member,
    "REFERRAL": _referral_create,
    "REFERRAL_STATUS": _referral_status,
    "REFERRAL_FOLLOW_UP": _follow_up,
    "HOUSEHOLD_UPDATE": _household_update,
    "CONFLICT_RESOLUTION": _resolve,
    "EMERGENCY": _emergency,
    "VISIT": _visit,
    "APPOINTMENT": _appointment,
}


def _summarise(error: ValidationError) -> str:
    # Field names and rules only; the submitted values are never echoed back or logged.
    parts = [f"{'.'.join(str(x) for x in e['loc'])}: {e['msg']}" for e in error.errors(include_input=False, include_url=False)[:4]]
    return "invalid payload (" + "; ".join(parts) + ")"


def _result(op: SyncOp, outcome: Outcome) -> OpResult:
    return OpResult(op_id=op.op_id, entity_type=op.entity_type, entity_id=op.entity_id, status=outcome.status,  # type: ignore[arg-type]
                    revision=outcome.revision, conflict_id=outcome.conflict_id, message=outcome.message)


def apply_operation(db: Session, who: Principal, device_id: str, op: SyncOp) -> tuple[OpResult, int]:
    """Applies one operation and commits it. Returns the result and the HTTP status a REST caller should use."""
    digest = _payload_hash(op)
    ledger = db.get(SyncOperation, op.op_id)
    if ledger is not None:
        if ledger.org_id != who.org_id or ledger.payload_hash != digest:
            return _result(op, Outcome("REJECTED", None, "this op_id was already used for different content")), 409
        if ledger.status != "DEFERRED":
            status = "DUPLICATE" if ledger.status == "APPLIED" else ledger.status
            return _result(op, Outcome(status, ledger.result_revision, ledger.message, ledger.conflict_id)), (200 if status != "CONFLICT" else 409)

    try:
        payload = PAYLOADS[op.entity_type].model_validate(op.payload)
    except ValidationError as exc:
        outcome = Outcome("REJECTED", None, _summarise(exc), http=422)
    else:
        outcome = Outcome("DEFERRED", None, "temporary clash with another request; retry", http=503)
        for _attempt in (1, 2):
            try:
                with db.begin_nested():
                    outcome = HANDLERS[op.entity_type](db, who, op, payload)  # type: ignore[operator]
                break
            except OpRejected as exc:
                outcome = Outcome("REJECTED", None, str(exc), http=exc.http)
                break
            except OpDeferred as exc:
                outcome = Outcome("DEFERRED", None, str(exc), http=409)
                break
            except IntegrityError:
                # Two requests created the same record at once: the second attempt finds it and answers as a repeat.
                continue

    stored = "APPLIED" if outcome.status in ("APPLIED", "DUPLICATE") else outcome.status
    if ledger is None:
        ledger = SyncOperation(op_id=op.op_id, org_id=who.org_id, worker_id=who.worker_id, device_id=device_id, entity_type=op.entity_type,
                               entity_id=op.entity_id, base_revision=op.base_revision, payload_hash=digest, status=stored)
        db.add(ledger)
    ledger.status = stored
    ledger.result_revision = outcome.revision
    ledger.conflict_id = outcome.conflict_id
    ledger.message = (outcome.message or "")[:300] or None
    db.commit()
    return _result(op, outcome), outcome.http
