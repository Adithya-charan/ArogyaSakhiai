from __future__ import annotations

from typing import Annotated, Literal

from fastapi import APIRouter, HTTPException, Query, Response, status
from sqlalchemy import func, or_, select

from app.api.deps import CurrentPrincipal, DbSession
from app.api.rest_ops import run_op
from app.core.security import Permission
from app.database.base import utcnow
from app.models import Referral
from app.schemas.api import FollowUpCreate, Page, ReferralCreate, ReferralPatch
from app.services.snapshots import WorkerNames, can_see_referral, iso, referral_data

router = APIRouter(prefix="/v1/referrals", tags=["referrals"])


def _row(db, who, local_id: str) -> Referral:
    row = db.scalar(select(Referral).where(Referral.org_id == who.org_id, Referral.local_id == local_id))
    if row is None or not can_see_referral(who, row):
        raise HTTPException(status.HTTP_404_NOT_FOUND, "referral not found")
    return row


@router.post("", status_code=status.HTTP_201_CREATED)
def create_referral(body: ReferralCreate, who: CurrentPrincipal, db: DbSession, response: Response) -> dict:
    payload = body.model_dump(mode="json", exclude={"local_id"})
    result, http = run_op(db, who, "REFERRAL", body.local_id, payload)
    response.status_code = http if http in (200, 201) else 200
    return {"outcome": result.status, "referral": referral_data(db, _row(db, who, body.local_id), WorkerNames(db, who.org_id))}


@router.get("", response_model=Page)
def list_referrals(who: CurrentPrincipal, db: DbSession, box: Annotated[Literal["inbox", "sent", "all"], Query()] = "all",
                   status_filter: Annotated[str | None, Query(alias="status", pattern=r"^[A-Z_]{3,20}$")] = None,
                   limit: Annotated[int, Query(ge=1, le=200)] = 50, offset: Annotated[int, Query(ge=0)] = 0) -> Page:
    mine = {"inbox": Referral.recipient_worker_id == who.worker_id, "sent": Referral.creator_worker_id == who.worker_id,
            "all": or_(Referral.recipient_worker_id == who.worker_id, Referral.creator_worker_id == who.worker_id)}[box]
    conditions = [Referral.org_id == who.org_id, Referral.deleted_at.is_(None), mine]
    if status_filter:
        conditions.append(Referral.status == status_filter)
    total = db.scalar(select(func.count()).select_from(Referral).where(*conditions)) or 0
    rows = db.scalars(select(Referral).where(*conditions).order_by(Referral.urgent.desc(), Referral.updated_at.desc(), Referral.local_id)
                      .limit(limit).offset(offset)).all()
    names = WorkerNames(db, who.org_id)
    return Page(items=[referral_data(db, r, names) for r in rows], limit=limit, offset=offset, total=total)


@router.get("/{local_id}")
def get_referral(local_id: str, who: CurrentPrincipal, db: DbSession) -> dict:
    return referral_data(db, _row(db, who, local_id), WorkerNames(db, who.org_id))


@router.patch("/{local_id}")
def patch_referral(local_id: str, body: ReferralPatch, who: CurrentPrincipal, db: DbSession) -> dict:
    """The receiving ANM acknowledges, then reviews. Repeating a step is harmless; reviewing before acknowledging is refused."""
    _row(db, who, local_id)
    result, _ = run_op(db, who, "REFERRAL_STATUS", local_id, {"status": body.status, "at": iso(utcnow())})
    return {"outcome": result.status, "referral": referral_data(db, _row(db, who, local_id), WorkerNames(db, who.org_id))}


@router.post("/{local_id}/follow-ups", status_code=status.HTTP_201_CREATED)
def add_follow_up(local_id: str, body: FollowUpCreate, who: CurrentPrincipal, db: DbSession) -> dict:
    _row(db, who, local_id)
    result, _ = run_op(db, who, "REFERRAL_FOLLOW_UP", local_id, {"event_id": body.event_id, "action": body.action, "at": iso(utcnow())})
    return {"outcome": result.status, "referral": referral_data(db, _row(db, who, local_id), WorkerNames(db, who.org_id))}
