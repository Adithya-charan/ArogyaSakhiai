"""Engine and session handling. The connection string is read once from the environment and never logged."""
from __future__ import annotations

from collections.abc import Iterator
from contextlib import contextmanager

from sqlalchemy import Engine, create_engine, event
from sqlalchemy.engine import make_url
from sqlalchemy.orm import Session, sessionmaker
from sqlalchemy.pool import StaticPool

from app.core.config import Settings, get_settings

_engine: Engine | None = None
_session_factory: sessionmaker[Session] | None = None


def normalise_url(raw: str) -> str:
    """Accepts the string exactly as Neon shows it and selects the psycopg 3 driver."""
    url = raw.strip()
    if url.startswith("postgres://"):
        url = "postgresql://" + url[len("postgres://"):]
    if url.startswith("postgresql://"):
        url = "postgresql+psycopg://" + url[len("postgresql://"):]
    return url


def build_engine(raw_url: str, settings: Settings | None = None, *, echo: bool = False) -> Engine:
    settings = settings or get_settings()
    url = make_url(normalise_url(raw_url))
    if url.get_backend_name() == "sqlite":
        # SQLite is used by the offline tests only (and to draft migrations). The two listeners are SQLAlchemy's documented
        # recipe so that SAVEPOINTs behave on pysqlite.
        engine = create_engine(url, echo=echo, poolclass=StaticPool, connect_args={"check_same_thread": False})

        @event.listens_for(engine, "connect")
        def _no_driver_transactions(dbapi_connection, _record):  # noqa: ANN001
            dbapi_connection.isolation_level = None

        @event.listens_for(engine, "begin")
        def _explicit_begin(connection):  # noqa: ANN001
            connection.exec_driver_sql("BEGIN")

        return engine

    host = url.host or ""
    connect_args: dict[str, object] = {"connect_timeout": settings.db_connect_timeout}
    if host not in ("localhost", "127.0.0.1", "::1") and "sslmode" not in url.query:
        connect_args["sslmode"] = "require"  # TLS is not optional for a remote database
    if "-pooler" in host:
        # Neon's pooled endpoint is PgBouncer in transaction mode: do not use server-side prepared statements.
        connect_args["prepare_threshold"] = None
    return create_engine(
        url,
        echo=echo,
        pool_size=settings.db_pool_size,
        max_overflow=settings.db_max_overflow,
        pool_pre_ping=True,       # a scaled-to-zero Neon compute drops idle connections; test before use
        pool_recycle=300,
        connect_args=connect_args,
    )


def init_engine(raw_url: str | None = None) -> Engine:
    global _engine, _session_factory
    settings = get_settings()
    if raw_url is None:
        if (settings.database_url or settings.neon_database_url) is None:
            raise RuntimeError("NEON_DATABASE_URL is not set")
        raw_url = (settings.database_url or settings.neon_database_url).get_secret_value()
    _engine = build_engine(raw_url, settings)
    _session_factory = sessionmaker(bind=_engine, expire_on_commit=False, autoflush=False)
    return _engine


def get_engine() -> Engine:
    if _engine is None:
        init_engine()
    assert _engine is not None
    return _engine


def dispose_engine() -> None:
    global _engine, _session_factory
    if _engine is not None:
        _engine.dispose()
    _engine = None
    _session_factory = None


def get_db() -> Iterator[Session]:
    """FastAPI dependency: one session per request, rolled back if the handler did not commit."""
    if _session_factory is None:
        init_engine()
    assert _session_factory is not None
    session = _session_factory()
    try:
        yield session
    except Exception:
        session.rollback()
        raise
    finally:
        session.close()


@contextmanager
def session_scope() -> Iterator[Session]:
    if _session_factory is None:
        init_engine()
    assert _session_factory is not None
    session = _session_factory()
    try:
        yield session
        session.commit()
    except Exception:
        session.rollback()
        raise
    finally:
        session.close()
