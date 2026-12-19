"""REST endpoints reuse the sync service, so a record behaves the same whichever way it arrives."""
from __future__ import annotations

from typing import Any
from uuid import uuid4

from fastapi import HTTPException, status
from sqlalchemy.orm import Session

from app.core.security import Principal
from app.schemas.sync import OpResult, SyncOp
from app.services.sync_service import apply_operation


def run_op(db: Session, who: Principal, entity_type: str, entity_id: str, payload: dict[str, Any], base_revision: int | None = None) -> tuple[OpResult, int]:
    op = SyncOp(op_id="rest-" + uuid4().hex, entity_type=entity_type, entity_id=entity_id, base_revision=base_revision, payload=payload)  # type: ignore[arg-type]
    result, http = apply_operation(db, who, who.device_id, op)
    if result.status == "REJECTED":
        raise HTTPException(http if http >= 400 else status.HTTP_422_UNPROCESSABLE_ENTITY, result.message or "rejected")
    if result.status == "CONFLICT":
        raise HTTPException(status.HTTP_409_CONFLICT, {"message": result.message, "conflict_id": result.conflict_id, "current_revision": result.revision})
    if result.status == "DEFERRED":
        raise HTTPException(status.HTTP_409_CONFLICT, result.message or "a dependency is not on the server yet")
    return result, http
