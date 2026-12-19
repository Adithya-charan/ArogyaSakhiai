"""visits and appointments (the ASHA's visit tasks and appointments, carried in shift packages)

Revision ID: 0003
Revises: 0002
"""
from alembic import op

revision = "0003"
down_revision = "0002"
branch_labels = None
depends_on = None


def upgrade() -> None:
    from app.models import Appointment, Visit
    bind = op.get_bind()
    Visit.__table__.create(bind, checkfirst=True)
    Appointment.__table__.create(bind, checkfirst=True)


def downgrade() -> None:
    op.drop_table("appointments")
    op.drop_table("visits")
