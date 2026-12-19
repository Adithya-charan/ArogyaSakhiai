"""ANM-facing shift handover: import a sealed package, list submissions, mark one reviewed. The importing ANM is authenticated and
role-checked here; the package itself is authenticated by the ASHA phone's device key inside the service."""
from __future__ import annotations

from fastapi import APIRouter, HTTPException, Request, status
from sqlalchemy import select

from app.api.deps import CurrentPrincipal, DbSession
from app.core.security import Role
from app.database.base import utcnow
from app.models import AuditLog, ShiftSubmission, Worker
from app.services.shift_package import PackageRejected, acknowledgement, hub_public_hex, import_package, review_receipt

router = APIRouter(prefix="/v1/shifts", tags=["shifts"])


def _view(s: ShiftSubmission, worker_code: str) -> dict:
    return {"id": str(s.id), "package_id": s.package_id, "shift_id": s.shift_id, "shift_date": s.shift_date, "worker": worker_code,
            "status": s.status, "review_status": s.review_status, "ops_total": s.ops_total, "ops_applied": s.ops_applied,
            "ops_duplicate": s.ops_duplicate, "ops_conflict": s.ops_conflict, "ops_rejected": s.ops_rejected,
            "households_touched": s.households_touched, "received_at": s.created_at.isoformat()}


@router.get("/hub-key")
def hub_key() -> dict:
    """The hub's public key; phones seal packages to it. Public by design."""
    return {"public_key_hex": hub_public_hex()}


@router.post("/import")
async def import_shift(request: Request, who: CurrentPrincipal, db: DbSession) -> dict:
    raw = await request.body()
    try:
        result = import_package(db, who, raw)
    except PackageRejected as e:
        db.rollback()
        code = status.HTTP_403_FORBIDDEN if e.code in ("FORBIDDEN", "WRONG_MANDAL") else status.HTTP_422_UNPROCESSABLE_ENTITY
        raise HTTPException(code, {"code": e.code, "message": str(e)}) from None
    return {"duplicate_package": result.duplicate_package, "acknowledgement": acknowledgement(result.submission),
            "results": result.results}


@router.get("")
def list_submissions(who: CurrentPrincipal, db: DbSession) -> dict:
    q = select(ShiftSubmission, Worker.worker_code).join(Worker, Worker.id == ShiftSubmission.worker_id).where(ShiftSubmission.org_id == who.org_id)
    if who.role is Role.ASHA:
        q = q.where(ShiftSubmission.worker_id == who.worker_id)
    rows = db.execute(q.order_by(ShiftSubmission.shift_date.desc(), ShiftSubmission.created_at.desc())).all()
    return {"submissions": [_view(s, code) for s, code in rows]}


@router.get("/receipt/{package_id}")
def receipt(package_id: str, who: CurrentPrincipal, db: DbSession) -> dict:
    """Signed review receipt for one package. An ASHA can fetch only her own; an ANM any in the mandal."""
    q = select(ShiftSubmission).where(ShiftSubmission.org_id == who.org_id, ShiftSubmission.package_id == package_id)
    if who.role is Role.ASHA:
        q = q.where(ShiftSubmission.worker_id == who.worker_id)
    sub = db.scalar(q)
    if sub is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "no such submission")
    return review_receipt(sub)


@router.post("/{submission_id}/review")
def review(submission_id: str, who: CurrentPrincipal, db: DbSession) -> dict:
    if who.role is not Role.ANM:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "only an ANM can review a shift submission")
    import uuid
    try:
        sid = uuid.UUID(submission_id)
    except ValueError:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "no such submission") from None
    sub = db.get(ShiftSubmission, sid)
    if sub is None or sub.org_id != who.org_id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "no such submission")
    sub.review_status, sub.reviewed_by_worker_id, sub.reviewed_at = "REVIEWED", who.worker_id, utcnow()
    db.add(AuditLog(org_id=who.org_id, actor_worker_id=who.worker_id, action="SHIFT_REVIEW", subject=sub.package_id, detail={}))
    db.commit()
    return {"id": str(sub.id), "review_status": sub.review_status}
