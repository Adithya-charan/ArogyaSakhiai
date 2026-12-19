from __future__ import annotations

from fastapi import APIRouter
from fastapi.responses import JSONResponse
from sqlalchemy import text

from app.database.session import get_engine

router = APIRouter(tags=["health"])


@router.get("/health")
def liveness() -> dict[str, str]:
    """Is the service up. Does not touch the database, so an outage there never makes a load balancer kill the process."""
    return {"status": "ok", "service": "aarogyamitra-sync"}


@router.get("/health/db")
def readiness() -> JSONResponse:
    """Can the service reach Neon. Says only reachable or not: no host name, no driver error text."""
    try:
        with get_engine().connect() as connection:
            connection.execute(text("SELECT 1"))
    except Exception:  # noqa: BLE001 - any failure means "not reachable"; details stay out of the response
        return JSONResponse({"status": "degraded", "database": "unreachable"}, status_code=503)
    return JSONResponse({"status": "ok", "database": "reachable"})
