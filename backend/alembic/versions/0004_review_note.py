"""ANM review note on a shift submission

Revision ID: 0004
Revises: 0003
"""
import sqlalchemy as sa
from alembic import op

revision = "0004"
down_revision = "0003"
branch_labels = None
depends_on = None


def upgrade() -> None:
    cols = {c["name"] for c in sa.inspect(op.get_bind()).get_columns("shift_submissions")}
    if "review_note" not in cols:
        op.add_column("shift_submissions", sa.Column("review_note", sa.String(500), nullable=True))


def downgrade() -> None:
    op.drop_column("shift_submissions", "review_note")
