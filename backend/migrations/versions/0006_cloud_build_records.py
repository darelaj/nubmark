"""Store build stages, journal entries and sessions under an owner's kit."""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects.postgresql import JSONB

revision = "0006_cloud_build_records"
down_revision = "0005_cloud_kits"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "cloud_build_records",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("kind", sa.String(7), nullable=False),
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("kit_id", sa.Uuid(), nullable=False),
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
        sa.CheckConstraint(
            "kind IN ('stage', 'journal', 'session')",
            name="ck_cloud_build_records_kind",
        ),
        sa.CheckConstraint("revision > 0", name="ck_cloud_build_records_revision"),
        sa.CheckConstraint(
            "jsonb_typeof(fields) = 'object'", name="ck_cloud_build_records_fields"
        ),
        sa.ForeignKeyConstraint(
            ["user_id", "kit_id"],
            ["cloud_kits.user_id", "cloud_kits.id"],
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("user_id", "kind", "id"),
    )
    op.create_index(
        "ix_cloud_build_records_kit",
        "cloud_build_records",
        ["user_id", "kit_id", "kind", "id"],
    )


def downgrade() -> None:
    op.drop_table("cloud_build_records")
