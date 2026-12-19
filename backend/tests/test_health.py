from __future__ import annotations

from sqlalchemy.exc import OperationalError


def test_liveness_needs_no_database(client):
    reply = client.get("/health")
    assert reply.status_code == 200
    assert reply.json()["status"] == "ok"


def test_readiness_reports_a_reachable_database(client):
    reply = client.get("/health/db")
    assert reply.status_code == 200
    assert reply.json() == {"status": "ok", "database": "reachable"}


def test_readiness_when_the_database_is_down_leaks_nothing(client, monkeypatch):
    def broken():
        raise OperationalError("SELECT 1", {}, Exception("could not connect to ep-secret-host.neon.tech password=hunter2"))

    monkeypatch.setattr("app.api.routes.health.get_engine", broken)
    reply = client.get("/health/db")
    assert reply.status_code == 503
    body = reply.text
    assert "degraded" in body and "neon" not in body.lower() and "hunter2" not in body and "password" not in body.lower()


def test_unexpected_errors_are_generic(client, monkeypatch):
    from app.api.routes import workers

    def boom(*_a, **_k):
        raise RuntimeError("secret internals: postgresql://user:pw@host/db")

    monkeypatch.setattr(workers, "_out", boom)
    # an authenticated call that reaches the broken helper
    from tests.conftest import ADMIN, Phone

    client.post("/v1/admin/organisations", headers=ADMIN, json={"code": "ORG-X", "name": "x"})
    phone = Phone(client, "ASHA-77", "ASHA", "ORG-X")
    assert phone.enrol().status_code == 201
    phone.login()
    reply = client.get("/v1/workers/me", headers=phone.h)
    assert reply.status_code == 500
    assert reply.json() == {"detail": "internal error"}
    assert "postgresql" not in reply.text


def test_validation_errors_do_not_echo_the_input(client, asha):
    reply = client.post("/v1/households", headers=asha.h, json={"local_id": "x", "head_name": "Secret Person Name", "bogus": 1})
    assert reply.status_code == 422
    assert "Secret Person Name" not in reply.text
