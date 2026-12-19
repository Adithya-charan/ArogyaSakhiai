from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, HTTPException, Query, Response, status
from sqlalchemy import func, select

from app.api.deps import CurrentPrincipal, DbSession
from app.api.rest_ops import run_op
from app.models import Household, HouseholdMember
from app.schemas.api import HouseholdUpsert, Page
from app.schemas.sync import PullResponse
from app.services.pull import pull
from app.services.snapshots import WorkerNames, household_data, member_data

router = APIRouter(prefix="/v1/households", tags=["households"])


def _payload(body: HouseholdUpsert) -> dict:
    return body.model_dump(mode="json", exclude={"local_id", "base_revision"})


@router.post("", status_code=status.HTTP_201_CREATED)
def create_household(body: HouseholdUpsert, who: CurrentPrincipal, db: DbSession, response: Response) -> dict:
    """Creates a household, or repeats safely: the same local_id with the same content is answered as already up to date."""
    result, http = run_op(db, who, "HOUSEHOLD", body.local_id, _payload(body), body.base_revision)
    response.status_code = http if http in (200, 201) else 200
    row = db.scalar(select(Household).where(Household.org_id == who.org_id, Household.local_id == body.local_id))
    return {"outcome": result.status, "household": household_data(row, WorkerNames(db, who.org_id))}


@router.put("/{local_id}")
def update_household(local_id: str, body: HouseholdUpsert, who: CurrentPrincipal, db: DbSession) -> dict:
    """Changes a household. `base_revision` must be the revision the caller last saw, otherwise 409 and nothing is overwritten."""
    if body.local_id != local_id:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "local_id in the body does not match the path")
    if body.base_revision is None:
        raise HTTPException(status.HTTP_428_PRECONDITION_REQUIRED, "base_revision is required to change an existing household")
    result, _ = run_op(db, who, "HOUSEHOLD", local_id, _payload(body), body.base_revision)
    row = db.scalar(select(Household).where(Household.org_id == who.org_id, Household.local_id == local_id))
    return {"outcome": result.status, "household": household_data(row, WorkerNames(db, who.org_id))}


@router.get("/sync", response_model=PullResponse)
def households_sync(who: CurrentPrincipal, db: DbSession, cursor: Annotated[int, Query(ge=0)] = 0,
                    limit: Annotated[int, Query(ge=1, le=500)] = 100) -> PullResponse:
    """Only the household and member changes after `cursor` (the full feed is /v1/sync/pull)."""
    return pull(db, who, cursor, limit, {"HOUSEHOLD", "HOUSEHOLD_MEMBER"})


@router.get("", response_model=Page)
def list_households(who: CurrentPrincipal, db: DbSession, limit: Annotated[int, Query(ge=1, le=200)] = 50,
                    offset: Annotated[int, Query(ge=0)] = 0) -> Page:
    base = (Household.org_id == who.org_id, Household.deleted_at.is_(None))
    total = db.scalar(select(func.count()).select_from(Household).where(*base)) or 0
    rows = db.scalars(select(Household).where(*base).order_by(Household.updated_at.desc(), Household.local_id).limit(limit).offset(offset)).all()
    names = WorkerNames(db, who.org_id)
    return Page(items=[household_data(r, names) for r in rows], limit=limit, offset=offset, total=total)


@router.get("/{local_id}")
def get_household(local_id: str, who: CurrentPrincipal, db: DbSession) -> dict:
    row = db.scalar(select(Household).where(Household.org_id == who.org_id, Household.local_id == local_id, Household.deleted_at.is_(None)))
    if row is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "household not found")
    names = WorkerNames(db, who.org_id)
    members = db.scalars(select(HouseholdMember).where(HouseholdMember.household_id == row.id, HouseholdMember.deleted_at.is_(None))
                         .order_by(HouseholdMember.local_id)).all()
    return {**household_data(row, names), "members": [member_data(m, names) for m in members]}
