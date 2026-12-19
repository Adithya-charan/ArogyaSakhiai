from __future__ import annotations

from typing import Annotated

import jwt
from fastapi import Depends, Header, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.security import Permission, Principal, can, constant_time_equals, decode_token
from app.database.session import get_db
from app.models import Device, Worker

_bearer = HTTPBearer(auto_error=False)
DbSession = Annotated[Session, Depends(get_db)]


def _unauthorised(detail: str = "authentication required") -> HTTPException:
    return HTTPException(status.HTTP_401_UNAUTHORIZED, detail, headers={"WWW-Authenticate": "Bearer"})


def get_principal(db: DbSession, credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(_bearer)]) -> Principal:
    """Who is calling. The token is only a claim: the worker and device are looked up again so a disabled worker or a
    revoked phone stops working at once, not when its token expires."""
    if credentials is None:
        raise _unauthorised()
    try:
        principal = decode_token(get_settings().jwt_secret_value, credentials.credentials)
    except (jwt.PyJWTError, ValueError, KeyError):
        raise _unauthorised("invalid or expired token") from None
    worker = db.get(Worker, principal.worker_id)
    device = db.scalar(select(Device).where(Device.device_id == principal.device_id))
    if (worker is None or worker.status != "ACTIVE" or worker.deleted_at is not None or worker.org_id != principal.org_id
            or device is None or device.revoked_at is not None or device.worker_id != worker.id):
        raise _unauthorised("invalid or expired token")
    return principal


CurrentPrincipal = Annotated[Principal, Depends(get_principal)]


def require(permission: Permission):
    def check(principal: CurrentPrincipal) -> Principal:
        if not can(principal.role, permission):
            raise HTTPException(status.HTTP_403_FORBIDDEN, f"a {principal.role.value} may not do this")
        return principal

    return check


def require_admin(x_admin_key: Annotated[str | None, Header()] = None) -> None:
    configured = get_settings().admin_api_key
    if configured is None or not configured.get_secret_value():
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "the admin API is not enabled on this server")
    if x_admin_key is None or not constant_time_equals(x_admin_key, configured.get_secret_value()):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid admin key")
