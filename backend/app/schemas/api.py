"""Bodies for the REST endpoints outside sync."""
from __future__ import annotations

import re
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field, field_validator

from app.schemas.sync import LOCAL_ID, Strict

DEVICE_ID = r"^[A-Za-z0-9_-]{6,64}$"
HEX = r"^[0-9a-fA-F]+$"


class OrganisationCreate(Strict):
    code: str = Field(pattern=r"^[A-Za-z0-9_-]{3,40}$")
    name: str = Field(min_length=1, max_length=200)


class OrganisationOut(BaseModel):
    id: str
    code: str
    name: str


class EnrolmentCreate(Strict):
    org_code: str = Field(pattern=r"^[A-Za-z0-9_-]{3,40}$")
    worker_code: str = Field(pattern=r"^[A-Za-z0-9_-]{2,40}$")
    role: Literal["ASHA", "ANM"]
    display_name: str | None = Field(default=None, max_length=120)


class EnrolmentOut(BaseModel):
    code: str
    expires_at: datetime
    org_code: str
    worker_code: str
    role: str


class EnrolRequest(Strict):
    enrolment_code: str = Field(min_length=8, max_length=24)
    device_id: str = Field(pattern=DEVICE_ID)
    public_key_hex: str = Field(min_length=60, max_length=400, pattern=HEX)
    signature: str = Field(min_length=20, max_length=300, pattern=HEX)


class EnrolResponse(BaseModel):
    worker_code: str
    role: str
    org_code: str


class ChallengeRequest(Strict):
    device_id: str = Field(pattern=DEVICE_ID)


class ChallengeResponse(BaseModel):
    challenge: str
    expires_in: int


class TokenRequest(Strict):
    device_id: str = Field(pattern=DEVICE_ID)
    challenge: str = Field(min_length=20, max_length=200)
    signature: str = Field(min_length=20, max_length=300, pattern=HEX)


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_in: int
    role: str
    worker_code: str


class WorkerOut(BaseModel):
    worker_code: str
    role: str
    display_name: str | None = None
    org_code: str


class HouseholdUpsert(Strict):
    """REST body for a household. `base_revision` is required to change an existing one (optimistic concurrency)."""

    local_id: str = Field(pattern=LOCAL_ID)
    head_name: str = Field(min_length=1, max_length=200)
    hamlet_or_ward: str = Field(default="", max_length=200)
    landmark: str = Field(default="", max_length=200)
    risk_level: str = Field(default="LOW", pattern=r"^[A-Z_]{1,20}$")
    has_pregnant_member: bool = False
    has_infant_member: bool = False
    total_members: int = Field(default=0, ge=0, le=60)
    notes: str = Field(default="", max_length=2000)
    is_synthetic: bool = True
    base_revision: int | None = Field(default=None, ge=0)


class ReferralCreate(Strict):
    local_id: str = Field(pattern=LOCAL_ID)
    member_ref: str = Field(pattern=LOCAL_ID)
    reason: str = Field(min_length=1, max_length=400)
    protocol_section: str | None = Field(default=None, pattern=r"^[A-Z]{2,4}-\d+(\.\d+)*$")
    urgent: bool = False
    recipient_worker_code: str = Field(min_length=1, max_length=40)
    created_at: datetime

    @field_validator("created_at")
    @classmethod
    def _aware(cls, value: datetime) -> datetime:
        if value.tzinfo is None:
            raise ValueError("timestamps must carry a timezone")
        return value


class ReferralPatch(Strict):
    status: Literal["ACKNOWLEDGED", "REVIEWED"]


class FollowUpCreate(Strict):
    event_id: str = Field(pattern=LOCAL_ID)
    action: Literal["REACHED_FACILITY", "DID_NOT_GO", "VISITED_AT_HOME", "NEEDS_HOME_VISIT"]


class EmergencyCreate(Strict):
    local_id: str = Field(pattern=LOCAL_ID)
    section_ids: list[str] = Field(min_length=1, max_length=12)
    trigger: Literal["DANGER_SIGN", "BUTTON", "VOICE"] = "DANGER_SIGN"
    household_ref: str | None = Field(default=None, pattern=LOCAL_ID)
    language: Literal["en", "hi", "te"] | None = None

    @field_validator("section_ids")
    @classmethod
    def _sections(cls, value: list[str]) -> list[str]:
        for item in value:
            if not re.match(r"^[A-Z]{2,4}-\d+(\.\d+)*$", item):
                raise ValueError("section ids look like ESC-3.1")
        return value


class Page(BaseModel):
    items: list[dict]
    limit: int
    offset: int
    total: int
