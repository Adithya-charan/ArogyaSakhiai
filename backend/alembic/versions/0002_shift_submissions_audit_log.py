"""shift submissions and audit log

Revision ID: 0002
Revises: 0001
"""
from alembic import op

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None


def upgrade() -> None:
    # Created from the models so the migration cannot drift from them. Not yet run against PostgreSQL (none installed here).
    from app.models import AuditLog, ShiftSubmission
    bind = op.get_bind()
    ShiftSubmission.__table__.create(bind, checkfirst=True)
    AuditLog.__table__.create(bind, checkfirst=True)


def downgrade() -> None:
    op.drop_table("audit_logs")
    op.drop_table("shift_submissions")
