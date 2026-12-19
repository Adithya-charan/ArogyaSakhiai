"""Request and response shapes. Strict by design: unknown fields are refused, lengths are bounded, ids are pattern-checked."""
from __future__ import annotations

from datetime import datetime
from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

LOCAL_ID = r"^[A-Za-z0-9_.:-]{3,64}$"
OP_ID = r"^[A-Za-z0-9_-]{8,64}$"
SECTION_ID = r"^[A-Z]{2,4}-\d+(\.\d+)*$"

EntityType = Literal[
    "HOUSEHOLD", "HOUSEHOLD_MEMBER", "REFERRAL", "REFERRAL_STATUS", "REFERRAL_FOLLOW_UP",
    "HOUSEHOLD_UPDATE", "CONFLICT_RESOLUTION", "EMERGENCY", "VISIT", "APPOINTMENT",
]
OpStatus = Literal["APPLIED", "DUPLICATE", "CONFLICT", "REJECTED", "DEFERRED"]


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)


def _aware(value: datetime | None) -> datetime | None:
    if value is not None and value.tzinfo is None:
        raise ValueError("timestamps must carry a timezone (use UTC, e.g. 2026-10-26T09:30:00Z)")
    return value


# ---- payloads, one per operation type -----------------------------------------------------------------------------

class HouseholdPayload(Strict):
    head_name: str = Field(min_length=1, max_length=200)
    hamlet_or_ward: str = Field(default="", max_length=200)
    landmark: str = Field(default="", max_length=200)
    risk_level: str = Field(default="LOW", pattern=r"^[A-Z_]{1,20}$")
    has_pregnant_member: bool = False
    has_infant_member: bool = False
    total_members: int = Field(default=0, ge=0, le=60)
    last_visited_at: datetime | None = None
    notes: str = Field(default="", max_length=2000)
    is_synthetic: bool = True

    _tz = field_validator("last_visited_at")(_aware)


class MemberPayload(Strict):
    household_local_id: str = Field(pattern=LOCAL_ID)
    full_name: str = Field(min_length=1, max_length=200)
    age_years: int = Field(default=0, ge=0, le=130)
    age_months: int = Field(default=0, ge=0, le=11)
    gender: str = Field(default="", max_length=20)
    relationship_to_head: str = Field(default="", max_length=80)
    clinical_tag: str = Field(default="", max_length=40)
    next_due_label: str = Field(default="", max_length=200)
    notes: str = Field(default="", max_length=2000)
    blood_group: str = Field(default="", max_length=10)
    chronic_conditions: str = Field(default="", max_length=1000)
    allergies: str = Field(default="", max_length=1000)
    maternal_gestational_info: str = Field(default="", max_length=1000)
    immunisation_history: str = Field(default="", max_length=1000)
    last_vitals_summary: str = Field(default="", max_length=1000)


class ReferralPayload(Strict):
    member_ref: str = Field(pattern=LOCAL_ID)
    reason: str = Field(min_length=1, max_length=400)
    protocol_section: str | None = Field(default=None, pattern=SECTION_ID)
    urgent: bool = False
    recipient_worker_code: str = Field(min_length=1, max_length=40)
    created_at: datetime

    _tz = field_validator("created_at")(_aware)


class ReferralStatusPayload(Strict):
    status: Literal["DELIVERED", "ACKNOWLEDGED", "REVIEWED"]
    at: datetime

    _tz = field_validator("at")(_aware)


class FollowUpPayload(Strict):
    event_id: str = Field(pattern=LOCAL_ID)
    action: Literal["REACHED_FACILITY", "DID_NOT_GO", "VISITED_AT_HOME", "NEEDS_HOME_VISIT"]
    at: datetime

    _tz = field_validator("at")(_aware)


class HouseholdUpdatePayload(Strict):
    entity_id: str = Field(pattern=LOCAL_ID)
    revision: int = Field(ge=1, le=100000)
    base_revision: int = Field(ge=0, le=100000)
    data: str = Field(min_length=1, max_length=400)
    kind: str = Field(default="NOTE", max_length=40)
    provenance: str = Field(default="CLOUD_SYNC", max_length=40)
    at: datetime

    _tz = field_validator("at")(_aware)

    @model_validator(mode="after")
    def _order(self) -> "HouseholdUpdatePayload":
        if self.revision <= self.base_revision:
            raise ValueError("revision must be greater than base_revision")
        return self


class ConflictResolutionPayload(Strict):
    conflict_id: str = Field(pattern=LOCAL_ID)
    chosen_version_id: str = Field(min_length=1, max_length=64)


class EmergencyPayload(Strict):
    section_ids: list[str] = Field(min_length=1, max_length=12)
    trigger: Literal["DANGER_SIGN", "BUTTON", "VOICE"] = "DANGER_SIGN"
    household_ref: str | None = Field(default=None, pattern=LOCAL_ID)
    language: Literal["en", "hi", "te"] | None = None
    at: datetime

    _tz = field_validator("at")(_aware)

    @field_validator("section_ids")
    @classmethod
    def _sections(cls, value: list[str]) -> list[str]:
        import re

        for item in value:
            if not re.match(SECTION_ID, item):
                raise ValueError("section ids look like ESC-3.1")
        return value


class VisitPayload(Strict):
    household_local_id: str = Field(pattern=LOCAL_ID)
    member_name: str = Field(default="", max_length=200)
    visit_type: str = Field(default="", max_length=40)
    priority: str = Field(default="", max_length=20)
    visit_status: str = Field(default="", max_length=20)
    scheduled_date_label: str = Field(default="", max_length=60)
    reason_summary: str = Field(default="", max_length=400)
    clinical_notes: str = Field(default="", max_length=4000)
    recorded_bp: str = Field(default="", max_length=20)
    recorded_temp_c: str = Field(default="", max_length=10)
    completed_at: datetime | None = None

    _tz = field_validator("completed_at")(_aware)


class AppointmentPayload(Strict):
    household_local_id: str = Field(pattern=LOCAL_ID)
    beneficiary_name: str = Field(default="", max_length=200)
    category: str = Field(default="", max_length=40)
    title: str = Field(default="", max_length=200)
    due_date_label: str = Field(default="", max_length=60)
    location_label: str = Field(default="", max_length=200)
    is_completed: bool = False
    notes: str = Field(default="", max_length=2000)


PAYLOADS: dict[str, type[Strict]] = {
    "HOUSEHOLD": HouseholdPayload,
    "HOUSEHOLD_MEMBER": MemberPayload,
    "REFERRAL": ReferralPayload,
    "REFERRAL_STATUS": ReferralStatusPayload,
    "REFERRAL_FOLLOW_UP": FollowUpPayload,
    "HOUSEHOLD_UPDATE": HouseholdUpdatePayload,
    "CONFLICT_RESOLUTION": ConflictResolutionPayload,
    "EMERGENCY": EmergencyPayload,
    "VISIT": VisitPayload,
    "APPOINTMENT": AppointmentPayload,
}


# ---- sync envelope ------------------------------------------------------------------------------------------------

class SyncOp(Strict):
    op_id: str = Field(pattern=OP_ID)
    entity_type: EntityType
    entity_id: str = Field(pattern=LOCAL_ID)
    base_revision: int | None = Field(default=None, ge=0)
    payload: dict[str, Any]
    client_time: datetime | None = None


class PushRequest(Strict):
    operations: list[SyncOp] = Field(min_length=1)


class OpResult(BaseModel):
    op_id: str
    entity_type: str
    entity_id: str
    status: OpStatus
    revision: int | None = None
    conflict_id: str | None = None
    message: str | None = None


class PushResponse(BaseModel):
    results: list[OpResult]
    server_time: datetime


class Change(BaseModel):
    seq: int
    entity_type: str
    entity_id: str
    revision: int
    deleted: bool = False
    data: dict[str, Any]


class PullResponse(BaseModel):
    changes: list[Change]
    cursor: int
    has_more: bool
    server_time: datetime


class Received(Strict):
    entity_type: EntityType
    entity_id: str = Field(pattern=LOCAL_ID)
    revision: int = Field(ge=0)


class AckRequest(Strict):
    cursor: int = Field(ge=0)
    received: list[Received] = Field(default_factory=list, max_length=500)


class AckResponse(BaseModel):
    acknowledged: int
    delivered: list[str]
