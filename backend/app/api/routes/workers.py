from __future__ import annotations

from typing import Annotated, Literal

from fastapi import APIRouter, Query
from sqlalchemy import select

from app.api.deps import CurrentPrincipal, DbSession
from app.models import Organisation, Worker
from app.schemas.api import WorkerOut

router = APIRouter(prefix="/v1/workers", tags=["workers"])


def _out(worker: Worker, org_code: str) -> WorkerOut:
    return WorkerOut(worker_code=worker.worker_code, role=worker.role, display_name=worker.display_name, org_code=org_code)


@router.get("/me", response_model=WorkerOut)
def me(who: CurrentPrincipal, db: DbSession) -> WorkerOut:
    worker = db.get(Worker, who.worker_id)
    org = db.get(Organisation, who.org_id)
    return _out(worker, org.code if org else "")


@router.get("", response_model=list[WorkerOut])
def list_workers(who: CurrentPrincipal, db: DbSession, role: Annotated[Literal["ASHA", "ANM"] | None, Query()] = None,
                 limit: Annotated[int, Query(ge=1, le=200)] = 50, offset: Annotated[int, Query(ge=0)] = 0) -> list[WorkerOut]:
    """Colleagues in the same organisation (a referral needs to name an ANM)."""
    query = select(Worker).where(Worker.org_id == who.org_id, Worker.status == "ACTIVE", Worker.deleted_at.is_(None))
    if role:
        query = query.where(Worker.role == role)
    org = db.get(Organisation, who.org_id)
    rows = db.scalars(query.order_by(Worker.worker_code).limit(limit).offset(offset)).all()
    return [_out(w, org.code if org else "") for w in rows]
