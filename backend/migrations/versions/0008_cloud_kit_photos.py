"""Store private, owner-scoped kit photo metadata."""

import sqlalchemy as sa
from alembic import op

revision = "0008_cloud_kit_photos"
down_revision = "0007_cloud_expenses"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "cloud_kit_photos",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("kit_id", sa.Uuid(), nullable=False),
        sa.Column("entry_id", sa.Uuid(), nullable=True),
        sa.Column("photo_type", sa.String(5), nullable=False),
        sa.Column("object_key", sa.Uuid(), nullable=False),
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
            "photo_type IN ('BOX', 'WIP', 'FINAL')", name="ck_cloud_photo_type"
        ),
        sa.CheckConstraint("revision > 0", name="ck_cloud_photo_revision"),
        sa.ForeignKeyConstraint(
            ["user_id", "kit_id"],
            ["cloud_kits.user_id", "cloud_kits.id"],
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("user_id", "id"),
        sa.UniqueConstraint("object_key"),
    )
    op.create_index(
        "ix_cloud_photos_kit", "cloud_kit_photos", ["user_id", "kit_id", "id"]
    )


def downgrade() -> None:
    op.drop_table("cloud_kit_photos")
