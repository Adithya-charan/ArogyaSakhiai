"""AarogyaMitra central sync service.

The Android app is local-first: Room on the phone is the working database and the app never needs this service to
function. This service is where records from many phones meet in Neon PostgreSQL. The phone only ever calls this API
over HTTPS; it never connects to the database and never holds the connection string.
"""
from __future__ import annotations

import logging
import time
import uuid
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from sqlalchemy.exc import DBAPIError, OperationalError, SQLAlchemyError

from app.api.routes import admin, ask, auth, dashboard, emergencies, health, households, referrals, sync, shifts, workers
from app.core.config import get_settings
from app.database.session import dispose_engine

log = logging.getLogger("aarogyamitra")
VERSION = "0.1.0"


@asynccontextmanager
async def lifespan(_: FastAPI):
    yield
    dispose_engine()


def create_app() -> FastAPI:
    settings = get_settings()
    production = settings.environment.lower() == "production"
    app = FastAPI(
        title="AarogyaMitra sync service", version=VERSION, lifespan=lifespan,
        docs_url=None if production else "/docs", redoc_url=None, openapi_url=None if production else "/openapi.json",
    )

    @app.middleware("http")
    async def request_log(request: Request, call_next):
        request_id = request.headers.get("x-request-id") or uuid.uuid4().hex[:12]
        started = time.perf_counter()
        response = await call_next(request)
        response.headers["X-Request-ID"] = request_id
        # Method, path and status only: never headers (tokens), query strings or bodies (patient data).
        log.info("%s %s -> %s in %.0f ms [%s]", request.method, request.url.path, response.status_code,
                 (time.perf_counter() - started) * 1000, request_id)
        return response

    @app.exception_handler(RequestValidationError)
    async def invalid_request(_: Request, exc: RequestValidationError) -> JSONResponse:
        # Where and why, never the submitted value.
        detail = [{"loc": [str(p) for p in e["loc"]], "msg": e["msg"]} for e in exc.errors()]
        return JSONResponse({"detail": detail}, status_code=422)

    @app.exception_handler(OperationalError)
    async def database_unreachable(_: Request, exc: OperationalError) -> JSONResponse:
        log.error("database operation failed: %s", type(exc.orig).__name__ if exc.orig else type(exc).__name__)
        if settings.environment.lower() != "production":
            # Development and tests only: the driver's own message (synthetic data, no credentials) so a failure can be diagnosed.
            log.error("database detail: %s", str(exc.orig)[:300] if exc.orig else "n/a")
        return JSONResponse({"detail": "the database is temporarily unavailable; try again"}, status_code=503, headers={"Retry-After": "5"})

    @app.exception_handler(SQLAlchemyError)
    async def database_error(_: Request, exc: SQLAlchemyError) -> JSONResponse:
        log.error("database error: %s", type(exc).__name__)
        return JSONResponse({"detail": "internal error"}, status_code=500)

    @app.exception_handler(Exception)
    async def unexpected(_: Request, exc: Exception) -> JSONResponse:
        log.error("unhandled error: %s", type(exc).__name__)
        return JSONResponse({"detail": "internal error"}, status_code=500)

    for module in (health, auth, admin, workers, households, referrals, emergencies, sync, shifts):
        app.include_router(module.router)
    app.include_router(ask.router)
    app.include_router(dashboard.router)
    app.include_router(dashboard.page)
    return app


app = create_app()
