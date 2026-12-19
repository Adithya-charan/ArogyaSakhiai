"""Test fixtures. The environment is set before the app is imported so tests can never pick up the real backend/.env
(and therefore never touch the real Neon database): they run on in-memory SQLite unless test_neon_live.py is asked to."""
from __future__ import annotations

import os

os.environ["NEON_DATABASE_URL"] = "sqlite://"
os.environ["MIGRATION_DATABASE_URL"] = ""
os.environ["JWT_SECRET"] = "unit-test-secret-unit-test-secret-0123456789"
os.environ["ADMIN_API_KEY"] = "unit-test-admin-key"
os.environ["ENVIRONMENT"] = "test"

import secrets  # noqa: E402
from collections.abc import Iterator  # noqa: E402
from dataclasses import dataclass, field  # noqa: E402
from datetime import datetime, timezone  # noqa: E402
from typing import Any  # noqa: E402

import pytest  # noqa: E402
from cryptography.hazmat.primitives import hashes, serialization  # noqa: E402
from cryptography.hazmat.primitives.asymmetric import ec  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from sqlalchemy.orm import Session, sessionmaker  # noqa: E402

from app.core import security  # noqa: E402
from app.database import session as dbsession  # noqa: E402
from app.database.base import Base  # noqa: E402
from app.database.session import build_engine, get_db  # noqa: E402
import app.main as app_main  # noqa: E402
from app.main import create_app  # noqa: E402

app_main.dispose_engine = lambda: None  # the test engine is owned by the fixture, not by the app's shutdown

ADMIN = {"X-Admin-Key": "unit-test-admin-key"}


def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


@pytest.fixture()
def engine():
    # HUB_TEST_DATABASE_URL (a throw-away PostgreSQL database) runs the same tests on PostgreSQL; the default is in-memory SQLite.
    url = os.environ.get("HUB_TEST_DATABASE_URL") or "sqlite://"
    eng = build_engine(url)
    Base.metadata.drop_all(eng)
    Base.metadata.create_all(eng)
    yield eng
    eng.dispose()


@pytest.fixture()
def factory(engine) -> sessionmaker[Session]:
    return sessionmaker(bind=engine, expire_on_commit=False, autoflush=False)


@pytest.fixture()
def db(factory) -> Iterator[Session]:
    session = factory()
    yield session
    session.close()


@pytest.fixture()
def client(engine, factory, db) -> Iterator[TestClient]:
    app = create_app()

    def override() -> Iterator[Session]:
        session = factory()
        try:
            yield session
        except Exception:
            session.rollback()
            raise
        finally:
            session.close()

    app.dependency_overrides[get_db] = override
    dbsession._engine = engine  # the health check reads the engine directly
    with TestClient(app, raise_server_exceptions=False) as c:
        send = c.request

        def request(*args, **kwargs):
            # These tests share ONE SQLite connection between every session, so a read the test left open would block the
            # app's first write. Postgres gives each session its own connection; this only mirrors that for the harness.
            db.rollback()
            return send(*args, **kwargs)

        c.request = request  # type: ignore[method-assign]
        yield c
    dbsession._engine = None


@dataclass
class Phone:
    """A phone as the backend sees it: a Keystore-style P-256 key, a worker identity and a token."""

    client: TestClient
    worker_code: str
    role: str
    org_code: str
    device_id: str = field(default_factory=lambda: "dev-" + secrets.token_hex(6))
    key: ec.EllipticCurvePrivateKey = field(default_factory=lambda: ec.generate_private_key(ec.SECP256R1()))
    token: str | None = None

    @property
    def public_hex(self) -> str:
        return self.key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo).hex()

    def sign(self, message: bytes, key: ec.EllipticCurvePrivateKey | None = None) -> str:
        return (key or self.key).sign(message, ec.ECDSA(hashes.SHA256())).hex()

    def enrol(self, code: str | None = None) -> Any:
        if code is None:
            code = self.client.post("/v1/admin/enrolments", headers=ADMIN, json={
                "org_code": self.org_code, "worker_code": self.worker_code, "role": self.role}).json()["code"]
        return self.client.post("/v1/auth/enrol", json={
            "enrolment_code": code, "device_id": self.device_id, "public_key_hex": self.public_hex,
            "signature": self.sign(security.enrol_message(self.device_id, self.public_hex, code))})

    def login(self) -> "Phone":
        challenge = self.client.post("/v1/auth/challenge", json={"device_id": self.device_id}).json()["challenge"]
        reply = self.client.post("/v1/auth/token", json={
            "device_id": self.device_id, "challenge": challenge, "signature": self.sign(security.auth_message(self.device_id, challenge))})
        assert reply.status_code == 200, reply.text
        self.token = reply.json()["access_token"]
        return self

    @property
    def h(self) -> dict[str, str]:
        return {"Authorization": f"Bearer {self.token}"}

    def op(self, entity_type: str, entity_id: str, payload: dict, base_revision: int | None = None, op_id: str | None = None) -> dict:
        return {"op_id": op_id or "op-" + secrets.token_hex(8), "entity_type": entity_type, "entity_id": entity_id,
                "base_revision": base_revision, "payload": payload}

    def push(self, *ops: dict) -> list[dict]:
        reply = self.client.post("/v1/sync/push", headers=self.h, json={"operations": list(ops)})
        assert reply.status_code == 200, reply.text
        return reply.json()["results"]


@pytest.fixture()
def org(client: TestClient) -> str:
    reply = client.post("/v1/admin/organisations", headers=ADMIN, json={"code": "ORG-ONE", "name": "Demo district (synthetic)"})
    assert reply.status_code == 201, reply.text
    return "ORG-ONE"


@pytest.fixture()
def make_phone(client: TestClient, org: str):
    def build(role: str, worker_code: str, org_code: str | None = None) -> Phone:
        phone = Phone(client, worker_code, role, org_code or org)
        reply = phone.enrol()
        assert reply.status_code == 201, reply.text
        return phone.login()

    return build


@pytest.fixture()
def asha(make_phone) -> Phone:
    return make_phone("ASHA", "ASHA-01")


@pytest.fixture()
def anm(make_phone) -> Phone:
    return make_phone("ANM", "ANM-01")


def household_payload(**overrides: Any) -> dict:
    base = {"head_name": "Synthetic Head One", "hamlet_or_ward": "Ward 4", "landmark": "near the school", "risk_level": "LOW",
            "has_pregnant_member": True, "has_infant_member": False, "total_members": 4, "notes": "synthetic", "is_synthetic": True}
    base.update(overrides)
    return base


def referral_payload(recipient: str = "ANM-01", **overrides: Any) -> dict:
    base = {"member_ref": "SYN-1042", "reason": "Severe headache and blurred vision at 34 weeks", "protocol_section": "ESC-3.1", "urgent": True,
            "recipient_worker_code": recipient, "created_at": now_iso()}
    base.update(overrides)
    return base
