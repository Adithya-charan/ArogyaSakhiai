"""ANM dashboard API for the hub's operator (the ANM at the laptop). Read-mostly, one mandal at a time, authenticated with the
hub's admin key (X-Admin-Key). Responses hold ids, counts and statuses; clinical free text is not returned here."""
from __future__ import annotations

from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, Query, status
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field
from sqlalchemy import func, select

from app.api.deps import DbSession, require_admin
from app.database.base import utcnow
from app.models import (Appointment, AuditLog, Device, EmergencyEvent, Household, HouseholdMember, Organisation, Referral, ShiftSubmission,
                        SyncConflict, Visit, Worker)

page = APIRouter(tags=["dashboard"])
router = APIRouter(prefix="/v1/dashboard", tags=["dashboard"], dependencies=[Depends(require_admin)])
_HTML = Path(__file__).resolve().parents[2] / "static" / "dashboard.html"


@page.get("/dashboard", include_in_schema=False)
def dashboard_page() -> FileResponse:
    return FileResponse(_HTML, media_type="text/html", headers={"Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", "Referrer-Policy": "no-referrer",
        "Content-Security-Policy": "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'"})


def _org(db, code: str) -> Organisation:
    org = db.scalar(select(Organisation).where(Organisation.code == code))
    if org is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "unknown mandal")
    return org


def _count(db, model, org_id, *where) -> int:
    return db.scalar(select(func.count()).select_from(model).where(model.org_id == org_id, *where)) or 0


@router.get("/organisations")
def organisations(db: DbSession) -> dict:
    return {"organisations": [{"code": o.code, "name": o.name} for o in db.scalars(select(Organisation).order_by(Organisation.code))]}


@router.get("/summary")
def summary(db: DbSession, org: str = Query(min_length=1, max_length=40)) -> dict:
    o = _org(db, org); i = o.id
    by_status = {s: n for s, n in db.execute(select(ShiftSubmission.status, func.count()).where(ShiftSubmission.org_id == i).group_by(ShiftSubmission.status))}
    return {
        "mandal": {"code": o.code, "name": o.name},
        "workers": {"asha": _count(db, Worker, i, Worker.role == "ASHA", Worker.deleted_at.is_(None)), "anm": _count(db, Worker, i, Worker.role == "ANM", Worker.deleted_at.is_(None)),
                    "disabled": _count(db, Worker, i, Worker.status == "DISABLED"), "devices": _count(db, Device, i, Device.revoked_at.is_(None))},
        "records": {"households": _count(db, Household, i), "members": _count(db, HouseholdMember, i), "visits": _count(db, Visit, i), "appointments": _count(db, Appointment, i),
                    "referrals": _count(db, Referral, i), "emergencies": _count(db, EmergencyEvent, i)},
        "submissions": {"total": sum(by_status.values()), "accepted": by_status.get("ACCEPTED", 0), "partial": by_status.get("PARTIAL", 0), "rejected": by_status.get("REJECTED", 0),
                        "pending_review": _count(db, ShiftSubmission, i, ShiftSubmission.review_status == "PENDING")},
        "conflicts_open": _count(db, SyncConflict, i, SyncConflict.resolved.is_(False)),
        "high_risk_households": _count(db, Household, i, Household.risk_level.in_(("HIGH", "CRITICAL"))),
        "generated_at": utcnow().isoformat(),
    }


@router.get("/workers")
def workers(db: DbSession, org: str = Query(min_length=1, max_length=40)) -> dict:
    o = _org(db, org); out = []
    for w in db.scalars(select(Worker).where(Worker.org_id == o.id, Worker.deleted_at.is_(None)).order_by(Worker.role, Worker.worker_code)):
        devs = db.scalars(select(Device).where(Device.worker_id == w.id)).all()
        subs = db.scalar(select(func.count()).select_from(ShiftSubmission).where(ShiftSubmission.worker_id == w.id)) or 0
        last = db.scalar(select(func.max(ShiftSubmission.created_at)).where(ShiftSubmission.worker_id == w.id))
        seen = max((d.last_seen_at for d in devs if d.last_seen_at), default=None)
        out.append({"worker_code": w.worker_code, "role": w.role, "name": w.display_name, "status": w.status, "devices": [{"device_id": d.device_id, "revoked": d.revoked_at is not None} for d in devs],
                    "submissions": subs, "last_submission": last.isoformat() if last else None, "last_seen": seen.isoformat() if seen else None})
    return {"workers": out}


class WorkerAction(BaseModel):
    action: str = Field(pattern="^(disable|enable|revoke_devices)$")


@router.post("/workers/{worker_code}")
def worker_action(worker_code: str, body: WorkerAction, db: DbSession, org: str = Query(min_length=1, max_length=40)) -> dict:
    o = _org(db, org)
    w = db.scalar(select(Worker).where(Worker.org_id == o.id, Worker.worker_code == worker_code, Worker.deleted_at.is_(None)))
    if w is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "no such worker")
    if body.action == "disable":
        w.status = "DISABLED"
    elif body.action == "enable":
        w.status = "ACTIVE"
    else:
        for d in db.scalars(select(Device).where(Device.worker_id == w.id, Device.revoked_at.is_(None))):
            d.revoked_at = utcnow()
    w.revision += 1
    db.add(AuditLog(org_id=o.id, actor_worker_id=None, action="WORKER_" + body.action.upper(), subject=w.worker_code, detail={"via": "dashboard"}))
    db.commit()
    return {"worker_code": w.worker_code, "status": w.status}


@router.get("/submissions")
def submissions(db: DbSession, org: str = Query(min_length=1, max_length=40), review: str | None = Query(default=None, pattern="^(PENDING|REVIEWED)$"),
                limit: int = Query(default=50, ge=1, le=200)) -> dict:
    o = _org(db, org)
    q = select(ShiftSubmission, Worker.worker_code).join(Worker, Worker.id == ShiftSubmission.worker_id).where(ShiftSubmission.org_id == o.id)
    if review:
        q = q.where(ShiftSubmission.review_status == review)
    rows = db.execute(q.order_by(ShiftSubmission.created_at.desc()).limit(limit)).all()
    return {"submissions": [{"id": str(s.id), "package_id": s.package_id, "shift_id": s.shift_id, "shift_date": s.shift_date, "worker": code, "status": s.status, "review_status": s.review_status,
                             "ops_total": s.ops_total, "ops_applied": s.ops_applied, "ops_duplicate": s.ops_duplicate, "ops_conflict": s.ops_conflict, "ops_rejected": s.ops_rejected,
                             "households_touched": s.households_touched, "note": s.review_note, "received_at": s.created_at.isoformat(),
                             "reviewed_at": s.reviewed_at.isoformat() if s.reviewed_at else None} for s, code in rows]}


class ReviewBody(BaseModel):
    note: str = Field(default="", max_length=500)


@router.post("/submissions/{submission_id}/review")
def review(submission_id: str, body: ReviewBody, db: DbSession, org: str = Query(min_length=1, max_length=40)) -> dict:
    import uuid
    o = _org(db, org)
    try:
        sub = db.get(ShiftSubmission, uuid.UUID(submission_id))
    except ValueError:
        sub = None
    if sub is None or sub.org_id != o.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "no such submission")
    sub.review_status, sub.reviewed_at, sub.review_note = "REVIEWED", utcnow(), body.note.strip() or None
    db.add(AuditLog(org_id=o.id, actor_worker_id=None, action="SHIFT_REVIEW", subject=sub.package_id, detail={"via": "dashboard", "has_note": bool(body.note.strip())}))
    db.commit()
    return {"id": str(sub.id), "review_status": sub.review_status}


@router.get("/conflicts")
def conflicts(db: DbSession, org: str = Query(min_length=1, max_length=40)) -> dict:
    o = _org(db, org)
    rows = db.scalars(select(SyncConflict).where(SyncConflict.org_id == o.id).order_by(SyncConflict.detected_at.desc()).limit(100)).all()
    return {"conflicts": [{"local_id": c.local_id, "entity_type": c.entity_type, "entity_id": c.entity_id, "versions": len(c.versions or []), "resolved": c.resolved,
                           "detected_at": c.detected_at.isoformat()} for c in rows]}


@router.get("/audit")
def audit(db: DbSession, org: str = Query(min_length=1, max_length=40), limit: int = Query(default=100, ge=1, le=500)) -> dict:
    o = _org(db, org)
    rows = db.execute(select(AuditLog, Worker.worker_code).join(Worker, Worker.id == AuditLog.actor_worker_id, isouter=True).where(AuditLog.org_id == o.id).order_by(AuditLog.seq.desc()).limit(limit)).all()
    return {"audit": [{"seq": a.seq, "at": a.created_at.isoformat(), "actor": code or "dashboard", "action": a.action, "subject": a.subject} for a, code in rows]}
