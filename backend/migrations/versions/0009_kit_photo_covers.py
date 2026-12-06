"""Allow a kit to use its own photo as its cover."""

import sqlalchemy as sa
from alembic import op

revision = "0009_kit_photo_covers"
down_revision = "0008_cloud_kit_photos"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("cloud_kits", sa.Column("cover_photo_id", sa.Uuid(), nullable=True))
    op.create_unique_constraint(
        "uq_cloud_kit_photos_cover", "cloud_kit_photos", ["user_id", "kit_id", "id"]
    )
    op.create_foreign_key(
        "fk_cloud_kits_cover_photo",
        "cloud_kits",
        "cloud_kit_photos",
        ["user_id", "id", "cover_photo_id"],
        ["user_id", "kit_id", "id"],
    )


def downgrade() -> None:
    op.drop_constraint("fk_cloud_kits_cover_photo", "cloud_kits", type_="foreignkey")
    op.drop_constraint("uq_cloud_kit_photos_cover", "cloud_kit_photos", type_="unique")
    op.drop_column("cloud_kits", "cover_photo_id")
