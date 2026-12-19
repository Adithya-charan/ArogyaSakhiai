"""What a phone sees of each entity, and who may see it."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.security import Permission, Principal, can
from app.models import (
    EmergencyEvent,
    Household,
    HouseholdMember,
    HouseholdUpdate,
    Referral,
    ReferralEvent,
    SyncConflict,
    Worker,
)


def iso(value: datetime | None) -> str | None:
    """UTC, ISO 8601, with a trailing Z, whatever offset the value arrived with."""
    return value.astimezone(timezone.utc).isoformat().replace("+00:00", "Z") if value else None


class WorkerNames:
    """worker uuid -> worker_code, looked up once per request."""

    def __init__(self, db: Session, org_id: UUID):
        self._db, self._org, self._cache = db, org_id, {}

    def code(self, worker_id: UUID | None) -> str | None:
        if worker_id is None:
            return None
        if worker_id not in self._cache:
            row = self._db.get(Worker, worker_id)
            self._cache[worker_id] = row.worker_code if row and row.org_id == self._org else None
        return self._cache[worker_id]


@dataclass
class Snapshot:
    revision: int
    deleted: bool
    data: dict[str, Any]


def household_data(row: Household, names: WorkerNames) -> dict[str, Any]:
    return {
        "local_id": row.local_id, "head_name": row.head_name, "hamlet_or_ward": row.hamlet_or_ward, "landmark": row.landmark,
        "risk_level": row.risk_level, "has_pregnant_member": row.has_pregnant_member, "has_infant_member": row.has_infant_member,
        "total_members": row.total_members, "last_visited_at": iso(row.last_visited_at), "notes": row.notes,
        "is_synthetic": row.is_synthetic, "owner_worker_code": names.code(row.owner_worker_id), "revision": row.revision,
        "updated_at": iso(row.updated_at),
    }


def member_data(row: HouseholdMember, names: WorkerNames) -> dict[str, Any]:
    return {
        "local_id": row.local_id, "household_local_id": row.household_local_id, "full_name": row.full_name,
        "age_years": row.age_years, "age_months": row.age_months, "gender": row.gender,
        "relationship_to_head": row.relationship_to_head, "clinical_tag": row.clinical_tag, "next_due_label": row.next_due_label,
        "notes": row.notes, "blood_group": row.blood_group, "chronic_conditions": row.chronic_conditions, "allergies": row.allergies,
        "maternal_gestational_info": row.maternal_gestational_info, "immunisation_history": row.immunisation_history,
        "last_vitals_summary": row.last_vitals_summary, "owner_worker_code": names.code(row.owner_worker_id),
        "revision": row.revision, "updated_at": iso(row.updated_at),
    }


def referral_data(db: Session, row: Referral, names: WorkerNames) -> dict[str, Any]:
    events = db.scalars(select(ReferralEvent).where(ReferralEvent.referral_id == row.id).order_by(ReferralEvent.occurred_at, ReferralEvent.created_at)).all()
    return {
        "local_id": row.local_id, "member_ref": row.member_ref, "reason": row.reason, "protocol_section": row.protocol_section,
        "urgent": row.urgent, "creator_worker_code": names.code(row.creator_worker_id),
        "recipient_worker_code": names.code(row.recipient_worker_id), "status": row.status, "revision": row.revision,
        "created_at": iso(row.created_at), "updated_at": iso(row.updated_at),
        "events": [
            {"kind": e.kind, "status": e.status, "action": e.action, "event_id": e.local_event_id,
             "actor_worker_code": names.code(e.actor_worker_id), "occurred_at": iso(e.occurred_at)}
            for e in events
        ],
    }


def update_data(row: HouseholdUpdate, names: WorkerNames) -> dict[str, Any]:
    return {
        "local_id": row.local_id, "entity_id": row.entity_id, "sender_worker_code": names.code(row.sender_worker_id),
        "revision": row.revision, "base_revision": row.base_revision, "kind": row.kind, "data": row.data,
        "provenance": row.provenance, "validation_status": row.validation_status, "occurred_at": iso(row.occurred_at),
    }


def conflict_data(row: SyncConflict, names: WorkerNames) -> dict[str, Any]:
    return {
        "local_id": row.local_id, "entity_type": row.entity_type, "entity_id": row.entity_id, "versions": row.versions,
        "resolved": row.resolved, "resolved_by_worker_code": names.code(row.resolved_by_worker_id),
        "chosen_version_id": row.chosen_version_id, "revision": row.revision, "detected_at": iso(row.detected_at),
        "resolved_at": iso(row.resolved_at),
    }


def emergency_data(row: EmergencyEvent, names: WorkerNames) -> dict[str, Any]:
    return {
        "local_id": row.local_id, "worker_code": names.code(row.worker_id), "household_ref": row.household_ref,
        "section_ids": row.section_ids, "trigger": row.trigger, "language": row.language, "status": row.status,
        "occurred_at": iso(row.occurred_at), "revision": row.revision,
    }


def can_see_referral(who: Principal, row: Referral) -> bool:
    return who.worker_id in (row.creator_worker_id, row.recipient_worker_id)


def can_see_emergency(who: Principal, row: EmergencyEvent) -> bool:
    return row.worker_id == who.worker_id or can(who.role, Permission.READ_ORG_EMERGENCIES)


def snapshot(db: Session, who: Principal, entity_type: str, local_id: str, names: WorkerNames) -> Snapshot | None:
    """The current state of one entity as `who` may see it, or None when it is absent or not theirs to see."""
    org = who.org_id
    if entity_type == "HOUSEHOLD":
        row = db.scalar(select(Household).where(Household.org_id == org, Household.local_id == local_id))
        return Snapshot(row.revision, row.deleted_at is not None, household_data(row, names)) if row else None
    if entity_type == "HOUSEHOLD_MEMBER":
        row = db.scalar(select(HouseholdMember).where(HouseholdMember.org_id == org, HouseholdMember.local_id == local_id))
        return Snapshot(row.revision, row.deleted_at is not None, member_data(row, names)) if row else None
    if entity_type == "REFERRAL":
        row = db.scalar(select(Referral).where(Referral.org_id == org, Referral.local_id == local_id))
        if row is None or not can_see_referral(who, row):
            return None
        return Snapshot(row.revision, row.deleted_at is not None, referral_data(db, row, names))
    if entity_type == "HOUSEHOLD_UPDATE":
        row = db.scalar(select(HouseholdUpdate).where(HouseholdUpdate.org_id == org, HouseholdUpdate.local_id == local_id))
        return Snapshot(row.revision, False, update_data(row, names)) if row else None
    if entity_type == "SYNC_CONFLICT":
        row = db.scalar(select(SyncConflict).where(SyncConflict.org_id == org, SyncConflict.local_id == local_id))
        return Snapshot(row.revision, False, conflict_data(row, names)) if row else None
    if entity_type == "EMERGENCY":
        row = db.scalar(select(EmergencyEvent).where(EmergencyEvent.org_id == org, EmergencyEvent.local_id == local_id))
        if row is None or not can_see_emergency(who, row):
            return None
        return Snapshot(row.revision, False, emergency_data(row, names))
    return None
