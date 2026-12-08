"""Track consumed refresh credentials for session reuse detection."""

import sqlalchemy as sa
from alembic import op

revision = "0004_consumed_refresh_tokens"
down_revision = "0003_auth_attempts"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "consumed_refresh_tokens",
        sa.Column("digest", sa.LargeBinary(), nullable=False),
        sa.Column("session_id", sa.Uuid(), nullable=False),
        sa.ForeignKeyConstraint(
            ["session_id"], ["auth_sessions.id"], ondelete="CASCADE"
        ),
        sa.PrimaryKeyConstraint("digest"),
    )
    op.create_index(
        "ix_consumed_refresh_tokens_session_id",
        "consumed_refresh_tokens",
        ["session_id"],
    )


def downgrade() -> None:
    op.drop_table("consumed_refresh_tokens")
