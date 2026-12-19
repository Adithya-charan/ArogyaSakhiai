"""Alembic environment. Migrations run from the command line, never at application start-up.

The database URL comes from MIGRATION_DATABASE_URL (preferred: Neon's direct, non-pooled host) or NEON_DATABASE_URL, read
from the process environment or backend/.env. It is passed to the engine in memory and never written to alembic.ini or logs.
"""
from __future__ import annotations

from logging.config import fileConfig

from alembic import context
from sqlalchemy import pool

from app.core.config import get_settings
from app.database.base import Base
from app.database.session import build_engine
from app import models  # noqa: F401  (registers every table on Base.metadata)

config = context.config
if config.config_file_name is not None:
    fileConfig(config.config_file_name, disable_existing_loggers=False)

target_metadata = Base.metadata


def _url() -> str:
    settings = get_settings()
    for secret in (settings.migration_database_url, settings.database_url, settings.neon_database_url):
        if secret is not None and secret.get_secret_value().strip():
            return secret.get_secret_value()
    raise RuntimeError("Set MIGRATION_DATABASE_URL or NEON_DATABASE_URL (in backend/.env or the environment) before running Alembic")


def run_migrations_offline() -> None:
    from app.database.session import normalise_url

    context.configure(url=normalise_url(_url()), target_metadata=target_metadata, literal_binds=True, dialect_opts={"paramstyle": "named"})
    with context.begin_transaction():
        context.run_migrations()


def run_migrations_online() -> None:
    engine = config.attributes.get("connection_engine") or build_engine(_url())
    with engine.connect() as connection:
        context.configure(connection=connection, target_metadata=target_metadata, compare_type=True)
        with context.begin_transaction():
            context.run_migrations()
    engine.dispose()


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()
