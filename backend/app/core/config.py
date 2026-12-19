"""Settings, read from the environment (and a git-ignored backend/.env). Secrets never appear in code, logs or error text."""
from __future__ import annotations

from functools import lru_cache
from pathlib import Path

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parents[2]


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=str(BACKEND_DIR / ".env"), env_file_encoding="utf-8", extra="ignore", populate_by_name=True)

    environment: str = Field(default="development", alias="ENVIRONMENT")

    # Neon PostgreSQL. Only this service ever holds it; the Android app talks to this API, never to the database.
    neon_database_url: SecretStr | None = Field(default=None, alias="NEON_DATABASE_URL")
    # Optional direct (non-pooled) endpoint for Alembic; Neon's "-pooler" host is PgBouncer, which is meant for the app, not for DDL.
    migration_database_url: SecretStr | None = Field(default=None, alias="MIGRATION_DATABASE_URL")

    # The local ANM hub's PostgreSQL. When set it is used instead of the Neon settings above (no cloud service is needed).
    database_url: SecretStr | None = Field(default=None, alias="DATABASE_URL")

    jwt_secret: SecretStr | None = Field(default=None, alias="JWT_SECRET")
    # Lets an operator create organisations and one-time enrolment codes. Unset = those endpoints answer 503. Never ships in the APK.
    admin_api_key: SecretStr | None = Field(default=None, alias="ADMIN_API_KEY")

    access_token_minutes: int = Field(default=15, alias="ACCESS_TOKEN_MINUTES", ge=1, le=240)
    challenge_seconds: int = Field(default=60, alias="CHALLENGE_SECONDS", ge=10, le=600)
    enrolment_hours: int = Field(default=24, alias="ENROLMENT_HOURS", ge=1, le=24 * 14)

    db_pool_size: int = Field(default=5, alias="DB_POOL_SIZE", ge=1, le=50)
    db_max_overflow: int = Field(default=5, alias="DB_MAX_OVERFLOW", ge=0, le=50)
    db_connect_timeout: int = Field(default=10, alias="DB_CONNECT_TIMEOUT", ge=1, le=60)

    # The hub's P-256 key pair for sealed shift packages. Created on first start; keep the file private and back it up.
    # Local generative RAG on the ANM hub (Ollama). Nothing leaves this computer.
    ollama_url: str = Field(default="http://127.0.0.1:11434", alias="OLLAMA_URL")
    rag_model: str = Field(default="qwen3:4b", alias="RAG_MODEL")
    rag_timeout_seconds: float = Field(default=60.0, alias="RAG_TIMEOUT_SECONDS")
    h5_dir: str = Field(default=str(BACKEND_DIR.parent / "h5"), alias="H5_DIR")
    protocol_dir: str = Field(default=str(BACKEND_DIR.parent / "h5_data" / "H5_Frontline_Health_Worker_Companion" / "data" / "protocols"), alias="PROTOCOL_DIR")

    hub_key_path: str = Field(default=str(BACKEND_DIR / "data" / "hub_key.pem"), alias="HUB_KEY_PATH")

    max_push_operations: int = Field(default=100, alias="MAX_PUSH_OPERATIONS", ge=1, le=500)

    @property
    def jwt_secret_value(self) -> str:
        if self.jwt_secret is None or len(self.jwt_secret.get_secret_value()) < 32:
            raise RuntimeError("JWT_SECRET must be set to at least 32 characters")
        return self.jwt_secret.get_secret_value()


@lru_cache
def get_settings() -> Settings:
    return Settings()
