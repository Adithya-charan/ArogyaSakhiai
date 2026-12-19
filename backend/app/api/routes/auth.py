"""Device sign-in. See app/core/security.py for the scheme; the 6-digit pairing code between phones plays no part here."""
from __future__ import annotations

from datetime import timedelta

from fastapi import APIRouter, HTTPException, status
from sqlalchemy import select

from app.api.deps import DbSession
from app.core.config import get_settings
from app.core.security import (
    Principal,
    Role,
    auth_message,
    check_challenge,
    enrol_message,
    hash_code,
    issue_token,
    make_challenge,
    verify_device_signature,
)
from app.database.base import utcnow
from app.models import Device, EnrolmentCode, Organisation, Worker
from app.schemas.api import ChallengeRequest, ChallengeResponse, EnrolRequest, EnrolResponse, TokenRequest, TokenResponse

router = APIRouter(prefix="/v1/auth", tags=["auth"])

_FAILED = "authentication failed"


@router.post("/enrol", response_model=EnrolResponse, status_code=status.HTTP_201_CREATED)
def enrol(body: EnrolRequest, db: DbSession) -> EnrolResponse:
    """Registers a phone's Keystore public key against a one-time code an operator issued. The phone proves it holds the
    private key by signing the request."""
    now = utcnow()
    record = db.scalar(select(EnrolmentCode).where(EnrolmentCode.code_hash == hash_code(body.enrolment_code)))
    if record is None or record.used_at is not None or record.expires_at < now:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid or expired enrolment code")
    if not verify_device_signature(body.public_key_hex, enrol_message(body.device_id, body.public_key_hex, body.enrolment_code), body.signature):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "the device signature did not verify")
    if db.scalar(select(Device).where(Device.device_id == body.device_id)) is not None:
        raise HTTPException(status.HTTP_409_CONFLICT, "this device is already enrolled")
    worker = db.scalar(select(Worker).where(Worker.org_id == record.org_id, Worker.worker_code == record.worker_code))
    if worker is None:
        worker = Worker(org_id=record.org_id, worker_code=record.worker_code, role=record.role, display_name=record.display_name)
        db.add(worker)
        db.flush()
    elif worker.role != record.role or worker.status != "ACTIVE":
        raise HTTPException(status.HTTP_409_CONFLICT, "this worker id exists with a different role or is disabled")
    db.add(Device(org_id=record.org_id, worker_id=worker.id, device_id=body.device_id, public_key_hex=body.public_key_hex.lower()))
    record.used_at = now
    record.used_by_device_id = body.device_id
    org = db.get(Organisation, record.org_id)
    db.commit()
    return EnrolResponse(worker_code=worker.worker_code, role=worker.role, org_code=org.code if org else "")


@router.post("/challenge", response_model=ChallengeResponse)
def challenge(body: ChallengeRequest) -> ChallengeResponse:
    """Answers for any device id (it does not say which ones exist). The challenge is signed by the server's secret and expires."""
    settings = get_settings()
    return ChallengeResponse(challenge=make_challenge(settings.jwt_secret_value, body.device_id), expires_in=settings.challenge_seconds)


@router.post("/token", response_model=TokenResponse)
def token(body: TokenRequest, db: DbSession) -> TokenResponse:
    settings = get_settings()
    secret = settings.jwt_secret_value
    device = db.scalar(select(Device).where(Device.device_id == body.device_id))
    worker = db.get(Worker, device.worker_id) if device is not None else None
    valid = (
        device is not None and worker is not None and device.revoked_at is None and worker.status == "ACTIVE" and worker.deleted_at is None
        and check_challenge(secret, body.device_id, body.challenge, settings.challenge_seconds)
        and verify_device_signature(device.public_key_hex, auth_message(body.device_id, body.challenge), body.signature)
    )
    if not valid:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, _FAILED)
    principal = Principal(worker.id, worker.org_id, Role(worker.role), worker.worker_code, device.device_id)
    device.last_seen_at = utcnow()
    db.commit()
    access, expires_in = issue_token(secret, principal, settings.access_token_minutes)
    return TokenResponse(access_token=access, expires_in=expires_in, role=worker.role, worker_code=worker.worker_code)
