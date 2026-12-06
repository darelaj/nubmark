"""Track a committed per-account stream of collection changes."""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects.postgresql import JSONB

revision = "0010_sync_change_feed"
down_revision = "0009_kit_photo_covers"
branch_labels = None
depends_on = None

RECORD_TABLES = (
    "cloud_kits",
    "cloud_build_records",
    "cloud_expenses",
    "cloud_kit_photos",
)

APPEND_CHANGE = """
CREATE FUNCTION nubmark_append_sync_change(record_table text, entry jsonb)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    owner_id uuid := (entry->>'user_id')::uuid;
    record_id uuid := (entry->>'id')::uuid;
    deleted_at timestamptz := (entry->>'deleted_at')::timestamptz;
    entity text;
    api_fields jsonb;
    event_value jsonb;
    position bigint;
BEGIN
    CASE record_table
        WHEN 'cloud_kits' THEN
            entity := 'kit';
            api_fields := entry->'fields'
                || jsonb_build_object('coverPhotoId', entry->'cover_photo_id');
        WHEN 'cloud_build_records' THEN
            entity := CASE entry->>'kind'
                WHEN 'stage' THEN 'buildStage'
                WHEN 'journal' THEN 'buildLogEntry'
                WHEN 'session' THEN 'buildSession'
            END;
            api_fields := entry->'fields'
                || jsonb_build_object('kitId', entry->'kit_id');
        WHEN 'cloud_expenses' THEN
            entity := 'expense';
            api_fields := entry->'fields'
                || jsonb_build_object('kitId', entry->'kit_id');
        WHEN 'cloud_kit_photos' THEN
            entity := 'kitPhoto';
            api_fields := jsonb_build_object(
                'kitId', entry->'kit_id',
                'entryId', entry->'entry_id',
                'type', entry->'photo_type'
            );
    END CASE;

    IF deleted_at IS NULL THEN
        event_value := jsonb_build_object('entity', entity, 'record', api_fields
            || jsonb_build_object(
                'id', record_id,
                'revision', entry->'revision',
                'createdAt', to_char(
                    (entry->>'created_at')::timestamptz AT TIME ZONE 'UTC',
                    'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'),
                'updatedAt', to_char(
                    (entry->>'updated_at')::timestamptz AT TIME ZONE 'UTC',
                    'YYYY-MM-DD"T"HH24:MI:SS.US"Z"')
            )
        );
    ELSE
        event_value := jsonb_build_object(
            'entity', entity, 'id', record_id, 'revision', entry->'revision',
            'deletedAt', to_char(
                deleted_at AT TIME ZONE 'UTC',
                    'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'
            )
        );
    END IF;

    INSERT INTO sync_states (user_id, last_sequence) VALUES (owner_id, 1)
        ON CONFLICT (user_id)
        DO UPDATE SET last_sequence = sync_states.last_sequence + 1
        RETURNING last_sequence INTO position;
    INSERT INTO sync_changes (user_id, sequence, value)
        VALUES (owner_id, position, event_value);
END;
$$
"""

CAPTURE_CHANGE = """
CREATE FUNCTION nubmark_capture_sync_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.revision = NEW.revision THEN
            RETURN NULL;
        END IF;
    END IF;
    PERFORM nubmark_append_sync_change(TG_TABLE_NAME, to_jsonb(NEW));
    RETURN NULL;
END;
$$
"""


def upgrade() -> None:
    op.create_table(
        "sync_states",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column(
            "stream_id",
            sa.Uuid(),
            server_default=sa.text("gen_random_uuid()"),
            nullable=False,
        ),
        sa.Column("last_sequence", sa.BigInteger(), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("user_id"),
        sa.UniqueConstraint("stream_id"),
    )
    op.create_table(
        "sync_changes",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("sequence", sa.BigInteger(), nullable=False),
        sa.Column("value", JSONB(), nullable=False),
        sa.ForeignKeyConstraint(
            ["user_id"], ["sync_states.user_id"], ondelete="CASCADE"
        ),
        sa.PrimaryKeyConstraint("user_id", "sequence"),
    )
    op.execute(
        "LOCK TABLE " + ", ".join(RECORD_TABLES) + " IN SHARE ROW EXCLUSIVE MODE"
    )
    op.execute(APPEND_CHANGE)
    for table in RECORD_TABLES:
        op.execute(
            f"SELECT nubmark_append_sync_change('{table}', to_jsonb(record)) "
            f"FROM {table} AS record ORDER BY user_id, id"
        )
    op.execute(CAPTURE_CHANGE)
    for table in RECORD_TABLES:
        op.execute(
            f"CREATE TRIGGER nubmark_sync_change AFTER INSERT OR UPDATE ON {table} "
            "FOR EACH ROW EXECUTE FUNCTION nubmark_capture_sync_change()"
        )


def downgrade() -> None:
    for table in reversed(RECORD_TABLES):
        op.execute(f"DROP TRIGGER nubmark_sync_change ON {table}")
    op.execute("DROP FUNCTION nubmark_capture_sync_change()")
    op.execute("DROP FUNCTION nubmark_append_sync_change(text, jsonb)")
    op.drop_table("sync_changes")
    op.drop_table("sync_states")
