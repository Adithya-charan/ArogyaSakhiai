"""Changes a phone has not seen yet, and the receipt it sends back."""
from __future__ import annotations

from uuid import UUID

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.security import Principal
from app.database.base import utcnow
from app.models import ChangeLog, Referral
from app.schemas.sync import AckRequest, AckResponse, Change, PullResponse
from app.services.snapshots import WorkerNames, snapshot
from app.services.sync_service import OpRejected, advance_referral


def pull(db: Session, who: Principal, cursor: int, limit: int, entity_types: set[str] | None = None) -> PullResponse:
    """Entities changed after `cursor`, as `who` may see them. Several changes to one entity in a page collapse to the newest.

    `cursor` in the answer is the last change-log position examined, even if its entity is not visible to this worker, so
    the phone never rescans hidden entries. The log is ordered by `seq`; a transaction that commits late can in theory
    land behind a cursor, which is why phones also de-duplicate by (entity, revision) when they apply a page.
    """
    query = select(ChangeLog).where(ChangeLog.org_id == who.org_id, ChangeLog.seq > cursor)
    if entity_types:
        query = query.where(ChangeLog.entity_type.in_(entity_types))
    rows = db.scalars(query.order_by(ChangeLog.seq).limit(limit + 1)).all()
    has_more = len(rows) > limit
    rows = list(rows[:limit])
    last_seq_for: dict[tuple[str, str], int] = {}
    for row in rows:
        last_seq_for[(row.entity_type, row.entity_id)] = row.seq
    names = WorkerNames(db, who.org_id)
    changes: list[Change] = []
    for row in rows:
        if last_seq_for[(row.entity_type, row.entity_id)] != row.seq:
            continue
        snap = snapshot(db, who, row.entity_type, row.entity_id, names)
        if snap is None:
            continue
        changes.append(Change(seq=row.seq, entity_type=row.entity_type, entity_id=row.entity_id, revision=snap.revision,
                              deleted=snap.deleted, data=snap.data))
    return PullResponse(changes=changes, cursor=rows[-1].seq if rows else cursor, has_more=has_more, server_time=utcnow())


def acknowledge(db: Session, who: Principal, body: AckRequest) -> AckResponse:
    """The phone confirms it stored what it pulled. For referrals that is what turns TRANSFERRING into DELIVERED."""
    delivered: list[str] = []
    for item in body.received:
        if item.entity_type != "REFERRAL":
            continue
        row = db.scalar(select(Referral).where(Referral.org_id == who.org_id, Referral.local_id == item.entity_id))
        if row is None or row.recipient_worker_id != who.worker_id or row.status not in ("TRANSFERRING", "PENDING_TRANSFER"):
            continue
        try:
            with db.begin_nested():
                advance_referral(db, who, row, "DELIVERED", utcnow(), None)
            delivered.append(row.local_id)
        except OpRejected:
            continue
    db.commit()
    return AckResponse(acknowledged=len(body.received), delivered=delivered)
