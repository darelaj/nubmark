"""Persist shared authentication rate limits."""

import sqlalchemy as sa
from alembic import op

revision = "0003_auth_attempts"
down_revision = "0002_auth_sessions"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "auth_attempts",
        sa.Column("source_digest", sa.LargeBinary(), nullable=False),
        sa.Column("attempts", sa.Integer(), nullable=False),
        sa.Column("reset_at", sa.DateTime(timezone=True), nullable=False),
        sa.PrimaryKeyConstraint("source_digest"),
    )
    op.create_index("ix_auth_attempts_reset_at", "auth_attempts", ["reset_at"])


def downgrade() -> None:
    op.drop_table("auth_attempts")
