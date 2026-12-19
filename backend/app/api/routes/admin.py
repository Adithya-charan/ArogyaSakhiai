"""Operator-only: create an organisation and issue one-time enrolment codes. Protected by X-Admin-Key (server environment only)."""
from __future__ import annotations

from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select

from app.api.deps import DbSession, require_admin
from app.core.config import get_settings
from app.core.security import hash_code, new_enrolment_code
from app.database.base import utcnow
from app.models import EnrolmentCode, Organisation
from app.schemas.api import EnrolmentCreate, EnrolmentOut, OrganisationCreate, OrganisationOut

router = APIRouter(prefix="/v1/admin", tags=["admin"], dependencies=[Depends(require_admin)])


@router.post("/organisations", response_model=OrganisationOut, status_code=status.HTTP_201_CREATED)
def create_organisation(body: OrganisationCreate, db: DbSession) -> OrganisationOut:
    if db.scalar(select(Organisation).where(Organisation.code == body.code)) is not None:
        raise HTTPException(status.HTTP_409_CONFLICT, "an organisation with this code already exists")
    org = Organisation(code=body.code, name=body.name)
    db.add(org)
    db.commit()
    return OrganisationOut(id=str(org.id), code=org.code, name=org.name)


@router.post("/enrolments", response_model=EnrolmentOut, status_code=status.HTTP_201_CREATED)
def create_enrolment(body: EnrolmentCreate, db: DbSession) -> EnrolmentOut:
    """The code is returned once and only its hash is stored. It works for one phone, once, until it expires."""
    org = db.scalar(select(Organisation).where(Organisation.code == body.org_code))
    if org is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "unknown organisation")
    code = new_enrolment_code()
    expires = utcnow() + timedelta(hours=get_settings().enrolment_hours)
    db.add(EnrolmentCode(org_id=org.id, worker_code=body.worker_code, role=body.role, display_name=body.display_name,
                         code_hash=hash_code(code), expires_at=expires))
    db.commit()
    return EnrolmentOut(code=code, expires_at=expires, org_code=org.code, worker_code=body.worker_code, role=body.role)
