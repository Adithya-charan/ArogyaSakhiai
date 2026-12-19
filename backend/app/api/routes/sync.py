"""The offline-first channel: push what is queued, pull what changed, confirm what was stored."""
from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, HTTPException, Query, status

from app.api.deps import CurrentPrincipal, DbSession
from app.core.config import get_settings
from app.database.base import utcnow
from app.schemas.sync import AckRequest, AckResponse, PullResponse, PushRequest, PushResponse
from app.services.pull import acknowledge, pull
from app.services.sync_service import apply_operation

router = APIRouter(prefix="/v1/sync", tags=["sync"])


@router.post("/push", response_model=PushResponse)
def push(body: PushRequest, who: CurrentPrincipal, db: DbSession) -> PushResponse:
    """Applies operations in the order sent. Each one is committed on its own, so a bad one never holds back the rest, and a
    repeated op_id returns what happened the first time instead of acting again."""
    limit = get_settings().max_push_operations
    if len(body.operations) > limit:
        raise HTTPException(status.HTTP_413_REQUEST_ENTITY_TOO_LARGE, f"send at most {limit} operations per request")
    results = [apply_operation(db, who, who.device_id, op)[0] for op in body.operations]
    return PushResponse(results=results, server_time=utcnow())


@router.get("/pull", response_model=PullResponse)
def pull_changes(who: CurrentPrincipal, db: DbSession, cursor: Annotated[int, Query(ge=0)] = 0,
                 limit: Annotated[int, Query(ge=1, le=500)] = 100) -> PullResponse:
    return pull(db, who, cursor, limit)


@router.post("/acknowledge", response_model=AckResponse)
def acknowledge_receipt(body: AckRequest, who: CurrentPrincipal, db: DbSession) -> AckResponse:
    return acknowledge(db, who, body)
