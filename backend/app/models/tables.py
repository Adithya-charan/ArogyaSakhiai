"""PostgreSQL schema, derived from the phones' Room entities (households, household_members, referral_records,
follow_up_events, household_update_events, conflict_records, emergency records, registered_devices).

Rules applied to every synchronised table:
  * `id` is a server UUID; `local_id` keeps the id the phone generated (REF-..., SYN-..., EMG-...), unique per organisation;
  * `revision` counts applied changes (optimistic concurrency); `deleted_at` is a soft delete;
  * all timestamps are timezone-aware UTC;
  * every applied change appends to `change_log`, which is what phones pull from.
Only synthetic records are accepted in this prototype (see `Household.is_synthetic`).
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any

import sqlalchemy as sa
from sqlalchemy.dialects import postgresql
from sqlalchemy.orm import Mapped, mapped_column

from app.database.base import Base, UTCDateTime, utcnow

JSONType = sa.JSON().with_variant(postgresql.JSONB(), "postgresql")
BigIntPk = sa.BigInteger().with_variant(sa.Integer(), "sqlite")  # SQLite only autoincrements INTEGER primary keys

ROLES = ("ASHA", "ANM")
REFERRAL_STATUSES = ("PENDING_TRANSFER", "TRANSFERRING", "DELIVERED", "ACKNOWLEDGED", "REVIEWED", "FAILED")


def _uuid_pk() -> Mapped[uuid.UUID]:
    return mapped_column(sa.Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)


def _org_fk() -> Mapped[uuid.UUID]:
    return mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("organisations.id"), nullable=False)


def _created() -> Mapped[datetime]:
    return mapped_column(UTCDateTime, nullable=False, default=utcnow)


def _updated() -> Mapped[datetime]:
    return mapped_column(UTCDateTime, nullable=False, default=utcnow, onupdate=utcnow)


class Organisation(Base):
    __tablename__ = "organisations"
    id: Mapped[uuid.UUID] = _uuid_pk()
    code: Mapped[str] = mapped_column(sa.String(40), nullable=False, unique=True)
    name: Mapped[str] = mapped_column(sa.String(200), nullable=False)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()


class Worker(Base):
    __tablename__ = "workers"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "worker_code", name="uq_workers_org_worker_code"),
        sa.CheckConstraint("role in ('ASHA','ANM')", name="role_valid"),
        sa.CheckConstraint("status in ('ACTIVE','DISABLED')", name="status_valid"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    worker_code: Mapped[str] = mapped_column(sa.String(40), nullable=False)  # e.g. ASHA-01 (the phone's workerId)
    role: Mapped[str] = mapped_column(sa.String(8), nullable=False)
    display_name: Mapped[str | None] = mapped_column(sa.String(120))
    status: Mapped[str] = mapped_column(sa.String(10), nullable=False, default="ACTIVE")
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()
    deleted_at: Mapped[datetime | None] = mapped_column(UTCDateTime)


class Device(Base):
    """A phone's Keystore identity (RegisteredDeviceEntity). Only its public key is stored."""

    __tablename__ = "devices"
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False, index=True)
    device_id: Mapped[str] = mapped_column(sa.String(64), nullable=False, unique=True)
    public_key_hex: Mapped[str] = mapped_column(sa.Text, nullable=False)
    enrolled_at: Mapped[datetime] = _created()
    last_seen_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    revoked_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()


class EnrolmentCode(Base):
    """One-time code an operator issues so a phone can register its key. Only a hash is kept."""

    __tablename__ = "enrolment_codes"
    __table_args__ = (sa.CheckConstraint("role in ('ASHA','ANM')", name="role_valid"),)
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    worker_code: Mapped[str] = mapped_column(sa.String(40), nullable=False)
    role: Mapped[str] = mapped_column(sa.String(8), nullable=False)
    display_name: Mapped[str | None] = mapped_column(sa.String(120))
    code_hash: Mapped[str] = mapped_column(sa.String(64), nullable=False, unique=True)
    expires_at: Mapped[datetime] = mapped_column(UTCDateTime, nullable=False)
    used_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    used_by_device_id: Mapped[str | None] = mapped_column(sa.String(64))
    created_at: Mapped[datetime] = _created()


class Household(Base):
    __tablename__ = "households"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "local_id", name="uq_households_org_local_id"),
        sa.Index("ix_households_org_updated", "org_id", "updated_at"),
        sa.CheckConstraint("is_synthetic", name="synthetic_only"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    owner_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    head_name: Mapped[str] = mapped_column(sa.String(200), nullable=False)
    hamlet_or_ward: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    landmark: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    risk_level: Mapped[str] = mapped_column(sa.String(20), nullable=False, default="LOW")
    has_pregnant_member: Mapped[bool] = mapped_column(sa.Boolean, nullable=False, default=False)
    has_infant_member: Mapped[bool] = mapped_column(sa.Boolean, nullable=False, default=False)
    total_members: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    last_visited_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    notes: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    is_synthetic: Mapped[bool] = mapped_column(sa.Boolean, nullable=False, default=True)
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()
    deleted_at: Mapped[datetime | None] = mapped_column(UTCDateTime)


class HouseholdMember(Base):
    __tablename__ = "household_members"
    __table_args__ = (sa.UniqueConstraint("org_id", "local_id", name="uq_household_members_org_local_id"),)
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    household_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("households.id"), nullable=False, index=True)
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    household_local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    owner_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    full_name: Mapped[str] = mapped_column(sa.String(200), nullable=False)
    age_years: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    age_months: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    gender: Mapped[str] = mapped_column(sa.String(20), nullable=False, default="")
    relationship_to_head: Mapped[str] = mapped_column(sa.String(80), nullable=False, default="")
    clinical_tag: Mapped[str] = mapped_column(sa.String(40), nullable=False, default="")
    next_due_label: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    notes: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    blood_group: Mapped[str] = mapped_column(sa.String(10), nullable=False, default="")
    chronic_conditions: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    allergies: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    maternal_gestational_info: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    immunisation_history: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    last_vitals_summary: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()
    deleted_at: Mapped[datetime | None] = mapped_column(UTCDateTime)


class Referral(Base):
    """ReferralRecordEntity. `member_ref` is an opaque register id, never a name."""

    __tablename__ = "referrals"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "local_id", name="uq_referrals_org_local_id"),
        sa.Index("ix_referrals_recipient_status", "org_id", "recipient_worker_id", "status"),
        sa.Index("ix_referrals_creator", "org_id", "creator_worker_id"),
        sa.CheckConstraint("status in ('PENDING_TRANSFER','TRANSFERRING','DELIVERED','ACKNOWLEDGED','REVIEWED','FAILED')", name="status_valid"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    member_ref: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    reason: Mapped[str] = mapped_column(sa.String(400), nullable=False)
    protocol_section: Mapped[str | None] = mapped_column(sa.String(40))
    urgent: Mapped[bool] = mapped_column(sa.Boolean, nullable=False, default=False)
    creator_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    recipient_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    status: Mapped[str] = mapped_column(sa.String(20), nullable=False, default="TRANSFERRING")
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()   # the phone's creation time is kept in referral_events (CREATED)
    updated_at: Mapped[datetime] = _updated()
    deleted_at: Mapped[datetime | None] = mapped_column(UTCDateTime)


class ReferralEvent(Base):
    """Status history: nothing here is ever updated or removed, so a referral's path stays auditable."""

    __tablename__ = "referral_events"
    __table_args__ = (
        sa.Index("ix_referral_events_referral_time", "referral_id", "occurred_at"),
        sa.UniqueConstraint("referral_id", "local_event_id", name="uq_referral_events_referral_local_event"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    referral_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("referrals.id"), nullable=False)
    local_event_id: Mapped[str | None] = mapped_column(sa.String(64))
    kind: Mapped[str] = mapped_column(sa.String(16), nullable=False)       # CREATED | STATUS | FOLLOW_UP
    status: Mapped[str | None] = mapped_column(sa.String(20))
    action: Mapped[str | None] = mapped_column(sa.String(24))
    actor_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    occurred_at: Mapped[datetime] = mapped_column(UTCDateTime, nullable=False)
    op_id: Mapped[str | None] = mapped_column(sa.String(64))
    created_at: Mapped[datetime] = _created()


class HouseholdUpdate(Base):
    """HouseholdUpdateEventEntity: a note about one register entity, with the revision chain used to detect clashes."""

    __tablename__ = "household_updates"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "local_id", name="uq_household_updates_org_local_id"),
        sa.Index("ix_household_updates_entity", "org_id", "entity_id", "revision"),
        sa.CheckConstraint("validation_status in ('APPLIED','CONFLICT','SUPERSEDED','RESOLVED')", name="validation_valid"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    entity_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    sender_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False)
    base_revision: Mapped[int] = mapped_column(sa.Integer, nullable=False)
    kind: Mapped[str] = mapped_column(sa.String(40), nullable=False, default="NOTE")
    data: Mapped[str] = mapped_column(sa.String(400), nullable=False)
    provenance: Mapped[str] = mapped_column(sa.String(40), nullable=False, default="CLOUD_SYNC")
    validation_status: Mapped[str] = mapped_column(sa.String(12), nullable=False, default="APPLIED")
    occurred_at: Mapped[datetime] = mapped_column(UTCDateTime, nullable=False)
    created_at: Mapped[datetime] = _created()


class SyncConflict(Base):
    """Two writers disagreed. Every version is kept in `versions`; an ANM picks one, nothing is overwritten silently."""

    __tablename__ = "sync_conflicts"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "local_id", name="uq_sync_conflicts_org_local_id"),
        sa.Index("ix_sync_conflicts_entity", "org_id", "entity_type", "entity_id"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    entity_type: Mapped[str] = mapped_column(sa.String(24), nullable=False)
    entity_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    versions: Mapped[Any] = mapped_column(JSONType, nullable=False)
    resolved: Mapped[bool] = mapped_column(sa.Boolean, nullable=False, default=False)
    resolved_by_worker_id: Mapped[uuid.UUID | None] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"))
    chosen_version_id: Mapped[str | None] = mapped_column(sa.String(64))
    detected_at: Mapped[datetime] = _created()
    resolved_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    updated_at: Mapped[datetime] = _updated()


class EmergencyEvent(Base):
    """An emergency raised on a phone: which protocol sections fired, never a transcript or raw audio."""

    __tablename__ = "emergency_events"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "local_id", name="uq_emergency_events_org_local_id"),
        sa.Index("ix_emergency_events_org_time", "org_id", "occurred_at"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    household_ref: Mapped[str | None] = mapped_column(sa.String(64))
    section_ids: Mapped[Any] = mapped_column(JSONType, nullable=False, default=list)
    trigger: Mapped[str] = mapped_column(sa.String(24), nullable=False, default="DANGER_SIGN")
    language: Mapped[str | None] = mapped_column(sa.String(8))
    status: Mapped[str] = mapped_column(sa.String(16), nullable=False, default="RAISED")
    occurred_at: Mapped[datetime] = mapped_column(UTCDateTime, nullable=False)
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()


class SyncOperation(Base):
    """Server-side ledger of operations already seen. A repeated op_id returns the stored answer instead of acting again."""

    __tablename__ = "sync_operations"
    __table_args__ = (sa.Index("ix_sync_operations_org_received", "org_id", "received_at"),)
    op_id: Mapped[str] = mapped_column(sa.String(64), primary_key=True)
    org_id: Mapped[uuid.UUID] = _org_fk()
    worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    device_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    entity_type: Mapped[str] = mapped_column(sa.String(24), nullable=False)
    entity_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    base_revision: Mapped[int | None] = mapped_column(sa.Integer)
    payload_hash: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    status: Mapped[str] = mapped_column(sa.String(12), nullable=False)      # APPLIED | CONFLICT | REJECTED | DEFERRED
    result_revision: Mapped[int | None] = mapped_column(sa.Integer)
    conflict_id: Mapped[str | None] = mapped_column(sa.String(64))
    message: Mapped[str | None] = mapped_column(sa.String(300))
    received_at: Mapped[datetime] = _created()


class ChangeLog(Base):
    """Append-only feed phones pull from (`seq` is the cursor). Holds ids and revisions only, no clinical text."""

    __tablename__ = "change_log"
    __table_args__ = (sa.Index("ix_change_log_org_seq", "org_id", "seq"),)
    seq: Mapped[int] = mapped_column(BigIntPk, primary_key=True, autoincrement=True)
    org_id: Mapped[uuid.UUID] = _org_fk()
    entity_type: Mapped[str] = mapped_column(sa.String(24), nullable=False)
    entity_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)   # the phone's local id
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False)
    created_at: Mapped[datetime] = _created()


class Visit(Base):
    """A visit task from the ASHA's Room `visit_tasks` (clinical notes and vitals as typed on the phone)."""

    __tablename__ = "visits"
    __table_args__ = (sa.UniqueConstraint("org_id", "local_id", name="uq_visits_org_local_id"),
                      sa.Index("ix_visits_org_household", "org_id", "household_local_id"))
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    owner_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    household_local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    member_name: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    visit_type: Mapped[str] = mapped_column(sa.String(40), nullable=False, default="")
    priority: Mapped[str] = mapped_column(sa.String(20), nullable=False, default="")
    visit_status: Mapped[str] = mapped_column(sa.String(20), nullable=False, default="")
    scheduled_date_label: Mapped[str] = mapped_column(sa.String(60), nullable=False, default="")
    reason_summary: Mapped[str] = mapped_column(sa.String(400), nullable=False, default="")
    clinical_notes: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    recorded_bp: Mapped[str] = mapped_column(sa.String(20), nullable=False, default="")
    recorded_temp_c: Mapped[str] = mapped_column(sa.String(10), nullable=False, default="")
    completed_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()


class Appointment(Base):
    __tablename__ = "appointments"
    __table_args__ = (sa.UniqueConstraint("org_id", "local_id", name="uq_appointments_org_local_id"),
                      sa.Index("ix_appointments_org_household", "org_id", "household_local_id"))
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    owner_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    household_local_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    beneficiary_name: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    category: Mapped[str] = mapped_column(sa.String(40), nullable=False, default="")
    title: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    due_date_label: Mapped[str] = mapped_column(sa.String(60), nullable=False, default="")
    location_label: Mapped[str] = mapped_column(sa.String(200), nullable=False, default="")
    is_completed: Mapped[bool] = mapped_column(sa.Boolean, nullable=False, default=False)
    notes: Mapped[str] = mapped_column(sa.Text, nullable=False, default="")
    revision: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=1)
    created_at: Mapped[datetime] = _created()
    updated_at: Mapped[datetime] = _updated()


class ShiftSubmission(Base):
    """One end-of-shift package received from an ASHA phone. `package_id` is unique, so a package imported twice is one row."""

    __tablename__ = "shift_submissions"
    __table_args__ = (
        sa.UniqueConstraint("org_id", "package_id", name="uq_shift_submissions_org_package"),
        sa.Index("ix_shift_submissions_org_date", "org_id", "shift_date"),
        sa.CheckConstraint("status in ('ACCEPTED','PARTIAL','REJECTED')", name="status_valid"),
        sa.CheckConstraint("review_status in ('PENDING','REVIEWED')", name="review_valid"),
    )
    id: Mapped[uuid.UUID] = _uuid_pk()
    org_id: Mapped[uuid.UUID] = _org_fk()
    worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    package_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    shift_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    shift_date: Mapped[str] = mapped_column(sa.String(10), nullable=False)   # YYYY-MM-DD
    device_id: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    checksum: Mapped[str] = mapped_column(sa.String(64), nullable=False)
    status: Mapped[str] = mapped_column(sa.String(10), nullable=False)
    ops_total: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    ops_applied: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    ops_duplicate: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    ops_conflict: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    ops_rejected: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    households_touched: Mapped[int] = mapped_column(sa.Integer, nullable=False, default=0)
    imported_by_worker_id: Mapped[uuid.UUID] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"), nullable=False)
    review_status: Mapped[str] = mapped_column(sa.String(10), nullable=False, default="PENDING")
    reviewed_by_worker_id: Mapped[uuid.UUID | None] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"))
    reviewed_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    review_note: Mapped[str | None] = mapped_column(sa.String(500))
    created_at: Mapped[datetime] = _created()


class AuditLog(Base):
    """Append-only record of who did what. Holds ids and counts, never names or clinical text."""

    __tablename__ = "audit_logs"
    __table_args__ = (sa.Index("ix_audit_logs_org_at", "org_id", "created_at"),)
    seq: Mapped[int] = mapped_column(BigIntPk, primary_key=True, autoincrement=True)
    org_id: Mapped[uuid.UUID] = _org_fk()
    actor_worker_id: Mapped[uuid.UUID | None] = mapped_column(sa.Uuid(as_uuid=True), sa.ForeignKey("workers.id"))
    action: Mapped[str] = mapped_column(sa.String(40), nullable=False)
    subject: Mapped[str] = mapped_column(sa.String(80), nullable=False)
    detail: Mapped[dict[str, Any]] = mapped_column(JSONType, nullable=False, default=dict)
    created_at: Mapped[datetime] = _created()


ALL_TABLES = [
    Organisation, Worker, Device, EnrolmentCode, Household, HouseholdMember, Referral, ReferralEvent,
    HouseholdUpdate, SyncConflict, EmergencyEvent, SyncOperation, ChangeLog, ShiftSubmission, AuditLog, Visit, Appointment,
]
