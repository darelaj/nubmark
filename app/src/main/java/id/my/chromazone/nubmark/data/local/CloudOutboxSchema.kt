package id.my.chromazone.nubmark.data.local

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val cloudOutboxTableStatements = listOf(
    """
    CREATE TABLE IF NOT EXISTS sync_capture (
        id INTEGER NOT NULL PRIMARY KEY,
        accountId TEXT,
        suspended INTEGER NOT NULL
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS sync_outbox (
        accountId TEXT NOT NULL,
        entity TEXT NOT NULL,
        recordId TEXT NOT NULL,
        parentKitId TEXT,
        deleted INTEGER NOT NULL,
        generation INTEGER NOT NULL,
        PRIMARY KEY (accountId, entity, recordId)
    )
    """.trimIndent(),
)

internal val cloudOutboxMigration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        cloudOutboxTableStatements.forEach(db::execSQL)
        installChangeCapture(db)
    }
}

internal val cloudOutboxCallback = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        installChangeCapture(db)
    }
}

internal enum class SyncSource(val table: String, val entity: String, val hasParent: Boolean) {
    KITS("kits", "kit", false),
    STAGES("build_stages", "buildStage", true),
    JOURNAL("build_logs", "buildLogEntry", true),
    SESSIONS("build_sessions", "buildSession", true),
    EXPENSES("expenses", "expense", true),
    PHOTOS("kit_photos", "kitPhoto", true),
}

private enum class CaptureEvent(val row: String, val deleted: Int) {
    INSERT("NEW", 0),
    UPDATE("NEW", 0),
    DELETE("OLD", 1),
}

internal fun changeCaptureStatements(): List<String> = SyncSource.entries.flatMap { source ->
    CaptureEvent.entries.map { event ->
        val parent = if (source.hasParent) "${event.row}.kitId" else "NULL"
        val record = "${event.row}.id"
        """
        CREATE TRIGGER IF NOT EXISTS sync_${source.table}_${event.name.lowercase()}
        AFTER ${event.name} ON ${source.table}
        WHEN EXISTS (
            SELECT 1 FROM sync_capture WHERE id = 1 AND suspended = 0 AND accountId IS NOT NULL
        )
        BEGIN
            INSERT INTO sync_outbox
                (accountId, entity, recordId, parentKitId, deleted, generation)
            SELECT accountId, '${source.entity}', $record, $parent, ${event.deleted}, 0
            FROM sync_capture AS capture
            WHERE capture.id = 1 AND NOT EXISTS (
                SELECT 1 FROM sync_outbox
                WHERE accountId = capture.accountId
                  AND entity = '${source.entity}' AND recordId = $record
            );
            UPDATE sync_outbox
            SET parentKitId = $parent, deleted = ${event.deleted}, generation = generation + 1
            WHERE accountId = (SELECT accountId FROM sync_capture WHERE id = 1)
              AND entity = '${source.entity}' AND recordId = $record;
        END
        """.trimIndent()
    }
}

private fun installChangeCapture(db: SupportSQLiteDatabase) {
    changeCaptureStatements().forEach(db::execSQL)
}
