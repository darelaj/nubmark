"""Store owner-scoped expense ledger entries."""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects.postgresql import JSONB

revision = "0007_cloud_expenses"
down_revision = "0006_cloud_build_records"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "cloud_expenses",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("kit_id", sa.Uuid(), nullable=True),
        sa.Column("fields", JSONB(), nullable=False),
        sa.Column("create_digest", sa.LargeBinary(), nullable=False),
        sa.Column("revision", sa.BigInteger(), server_default="1", nullable=False),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.Column("deleted_at", sa.DateTime(timezone=True), nullable=True),
        sa.CheckConstraint("revision > 0", name="ck_cloud_expenses_revision"),
        sa.CheckConstraint(
            "jsonb_typeof(fields) = 'object'", name="ck_cloud_expenses_fields"
        ),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.ForeignKeyConstraint(
            ["user_id", "kit_id"], ["cloud_kits.user_id", "cloud_kits.id"]
        ),
        sa.PrimaryKeyConstraint("user_id", "id"),
    )
    op.create_index(
        "ix_cloud_expenses_kit", "cloud_expenses", ["user_id", "kit_id", "id"]
    )


def downgrade() -> None:
    op.drop_table("cloud_expenses")
