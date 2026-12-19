from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Query, Response, status
from sqlalchemy import func, or_, select

from app.api.deps import CurrentPrincipal, DbSession
from app.api.rest_ops import run_op
from app.core.security import Permission, can
from app.database.base import utcnow
from app.models import EmergencyEvent
from app.schemas.api import EmergencyCreate, Page
from app.services.snapshots import WorkerNames, emergency_data, iso

router = APIRouter(prefix="/v1/emergencies", tags=["emergencies"])


@router.post("", status_code=status.HTTP_201_CREATED)
def create_emergency(body: EmergencyCreate, who: CurrentPrincipal, db: DbSession, response: Response) -> dict:
    """Records that an emergency was raised: protocol section ids only, never a transcript or audio. This is a record for
    the ANM and for review; the phone's own danger-sign screen never waits for it."""
    payload = body.model_dump(mode="json", exclude={"local_id"})
    payload["at"] = iso(utcnow())
    result, http = run_op(db, who, "EMERGENCY", body.local_id, payload)
    response.status_code = http if http in (200, 201) else 200
    row = db.scalar(select(EmergencyEvent).where(EmergencyEvent.org_id == who.org_id, EmergencyEvent.local_id == body.local_id))
    return {"outcome": result.status, "emergency": emergency_data(row, WorkerNames(db, who.org_id))}


@router.get("", response_model=Page)
def list_emergencies(who: CurrentPrincipal, db: DbSession, limit: Annotated[int, Query(ge=1, le=200)] = 50,
                     offset: Annotated[int, Query(ge=0)] = 0) -> Page:
    conditions = [EmergencyEvent.org_id == who.org_id]
    if not can(who.role, Permission.READ_ORG_EMERGENCIES):
        conditions.append(EmergencyEvent.worker_id == who.worker_id)
    total = db.scalar(select(func.count()).select_from(EmergencyEvent).where(*conditions)) or 0
    rows = db.scalars(select(EmergencyEvent).where(*conditions).order_by(EmergencyEvent.occurred_at.desc()).limit(limit).offset(offset)).all()
    names = WorkerNames(db, who.org_id)
    return Page(items=[emergency_data(r, names) for r in rows], limit=limit, offset=offset, total=total)
