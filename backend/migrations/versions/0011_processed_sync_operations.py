"""Persist per-account acknowledgments for idempotent sync pushes."""

import sqlalchemy as sa
from alembic import op

revision = "0011_processed_sync_ops"
down_revision = "0010_sync_change_feed"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "processed_sync_operations",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("operation_id", sa.Uuid(), nullable=False),
        sa.Column("request_digest", sa.LargeBinary(), nullable=False),
        sa.Column("revision", sa.BigInteger(), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("user_id", "operation_id"),
    )


def downgrade() -> None:
    op.drop_table("processed_sync_operations")
