from datetime import datetime
from typing import Any
from uuid import UUID, uuid4

from flask_sqlalchemy import SQLAlchemy
from sqlalchemy import (
    BigInteger,
    CheckConstraint,
    DateTime,
    ForeignKey,
    ForeignKeyConstraint,
    Index,
    LargeBinary,
    String,
    UniqueConstraint,
    Uuid,
    func,
)
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column


class Model(DeclarativeBase):
    pass


db = SQLAlchemy(model_class=Model)


class User(db.Model):
    __tablename__ = "users"
    __table_args__ = (
        CheckConstraint(
            "email = lower(btrim(email)) AND length(email) > 0",
            name="ck_users_email_canonical",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    email: Mapped[str] = mapped_column(String(254), unique=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )


class AuthSession(db.Model):
    __tablename__ = "auth_sessions"
    __table_args__ = (
        CheckConstraint(
            "access_expires_at <= refresh_expires_at",
            name="ck_auth_sessions_expiration_order",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True
    )
    access_digest: Mapped[bytes] = mapped_column(LargeBinary, unique=True)
    refresh_digest: Mapped[bytes] = mapped_column(LargeBinary, unique=True)
    access_expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    refresh_expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class AuthAttempt(db.Model):
    __tablename__ = "auth_attempts"

    source_digest: Mapped[bytes] = mapped_column(LargeBinary, primary_key=True)
    attempts: Mapped[int]
    reset_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class ConsumedRefreshToken(db.Model):
    __tablename__ = "consumed_refresh_tokens"

    digest: Mapped[bytes] = mapped_column(LargeBinary, primary_key=True)
    session_id: Mapped[UUID] = mapped_column(
        ForeignKey("auth_sessions.id", ondelete="CASCADE"), index=True
    )


class CloudKit(db.Model):
    __tablename__ = "cloud_kits"
    __table_args__ = (
        ForeignKeyConstraint(
            ["user_id", "id", "cover_photo_id"],
            [
                "cloud_kit_photos.user_id",
                "cloud_kit_photos.kit_id",
                "cloud_kit_photos.id",
            ],
            name="fk_cloud_kits_cover_photo",
            use_alter=True,
        ),
        CheckConstraint("revision > 0", name="ck_cloud_kits_revision"),
        CheckConstraint("jsonb_typeof(fields) = 'object'", name="ck_cloud_kits_fields"),
    )

    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    cover_photo_id: Mapped[UUID | None] = mapped_column(Uuid)
    fields: Mapped[dict[str, Any]] = mapped_column(JSONB)
    create_digest: Mapped[bytes] = mapped_column(LargeBinary)
    revision: Mapped[int] = mapped_column(BigInteger, server_default="1")
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class CloudBuildRecord(db.Model):
    __tablename__ = "cloud_build_records"
    __table_args__ = (
        ForeignKeyConstraint(
            ["user_id", "kit_id"],
            ["cloud_kits.user_id", "cloud_kits.id"],
            ondelete="CASCADE",
        ),
        CheckConstraint(
            "kind IN ('stage', 'journal', 'session')",
            name="ck_cloud_build_records_kind",
        ),
        CheckConstraint("revision > 0", name="ck_cloud_build_records_revision"),
        CheckConstraint(
            "jsonb_typeof(fields) = 'object'", name="ck_cloud_build_records_fields"
        ),
        Index("ix_cloud_build_records_kit", "user_id", "kit_id", "kind", "id"),
    )

    user_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    kind: Mapped[str] = mapped_column(String(7), primary_key=True)
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    kit_id: Mapped[UUID] = mapped_column(Uuid)
    fields: Mapped[dict[str, Any]] = mapped_column(JSONB)
    create_digest: Mapped[bytes] = mapped_column(LargeBinary)
    revision: Mapped[int] = mapped_column(BigInteger, server_default="1")
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class CloudExpense(db.Model):
    __tablename__ = "cloud_expenses"
    __table_args__ = (
        ForeignKeyConstraint(
            ["user_id", "kit_id"], ["cloud_kits.user_id", "cloud_kits.id"]
        ),
        CheckConstraint("revision > 0", name="ck_cloud_expenses_revision"),
        CheckConstraint(
            "jsonb_typeof(fields) = 'object'", name="ck_cloud_expenses_fields"
        ),
        Index("ix_cloud_expenses_kit", "user_id", "kit_id", "id"),
    )

    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    kit_id: Mapped[UUID | None] = mapped_column(Uuid)
    fields: Mapped[dict[str, Any]] = mapped_column(JSONB)
    create_digest: Mapped[bytes] = mapped_column(LargeBinary)
    revision: Mapped[int] = mapped_column(BigInteger, server_default="1")
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class CloudKitPhoto(db.Model):
    __tablename__ = "cloud_kit_photos"
    __table_args__ = (
        UniqueConstraint("user_id", "kit_id", "id", name="uq_cloud_kit_photos_cover"),
        ForeignKeyConstraint(
            ["user_id", "kit_id"],
            ["cloud_kits.user_id", "cloud_kits.id"],
            ondelete="CASCADE",
        ),
        CheckConstraint(
            "photo_type IN ('BOX', 'WIP', 'FINAL')", name="ck_cloud_photo_type"
        ),
        CheckConstraint("revision > 0", name="ck_cloud_photo_revision"),
        Index("ix_cloud_photos_kit", "user_id", "kit_id", "id"),
    )

    user_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    kit_id: Mapped[UUID] = mapped_column(Uuid)
    entry_id: Mapped[UUID | None] = mapped_column(Uuid)
    photo_type: Mapped[str] = mapped_column(String(5))
    object_key: Mapped[UUID] = mapped_column(Uuid, unique=True)
    create_digest: Mapped[bytes] = mapped_column(LargeBinary)
    revision: Mapped[int] = mapped_column(BigInteger, server_default="1")
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

    @property
    def fields(self) -> dict[str, Any]:
        return {
            "type": self.photo_type,
            "entryId": str(self.entry_id) if self.entry_id else None,
        }


class SyncState(db.Model):
    __tablename__ = "sync_states"

    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    stream_id: Mapped[UUID] = mapped_column(
        Uuid, unique=True, server_default=func.gen_random_uuid()
    )
    last_sequence: Mapped[int] = mapped_column(BigInteger)


class SyncChange(db.Model):
    __tablename__ = "sync_changes"

    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("sync_states.user_id", ondelete="CASCADE"), primary_key=True
    )
    sequence: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    value: Mapped[dict[str, Any]] = mapped_column(JSONB)


class ProcessedSyncOperation(db.Model):
    __tablename__ = "processed_sync_operations"

    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    operation_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    request_digest: Mapped[bytes] = mapped_column(LargeBinary)
    revision: Mapped[int] = mapped_column(BigInteger)
