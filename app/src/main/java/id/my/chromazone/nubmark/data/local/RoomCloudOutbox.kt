package id.my.chromazone.nubmark.data.local

import androidx.room.withTransaction

internal class RoomCloudOutbox(private val database: NubmarkDatabase) {
    private val dao = database.cloudOutbox()

    suspend fun beginCapture(accountId: String) = database.withTransaction {
        require(accountId.isNotBlank())
        val existing = dao.capture()
        if (existing?.accountId == accountId && !existing.suspended) return@withTransaction
        dao.setCapture(SyncCaptureEntity(accountId = accountId))
        val sqlite = database.openHelper.writableDatabase
        for (source in SyncSource.entries) {
            val parent = if (source.hasParent) "kitId" else "NULL"
            sqlite.execSQL(
                """
                UPDATE sync_outbox SET generation = generation + 1, deleted = 0,
                    parentKitId = (
                        SELECT $parent FROM ${source.table} WHERE id = sync_outbox.recordId
                    )
                WHERE accountId = ? AND entity = ?
                  AND recordId IN (SELECT id FROM ${source.table})
                """.trimIndent(),
                arrayOf(accountId, source.entity),
            )
            sqlite.execSQL(
                """
                INSERT OR IGNORE INTO sync_outbox
                    (accountId, entity, recordId, parentKitId, deleted, generation)
                SELECT ?, ?, id, $parent, 0, 1 FROM ${source.table}
                """.trimIndent(),
                arrayOf(accountId, source.entity),
            )
        }
    }

    suspend fun pauseCapture(accountId: String) = database.withTransaction {
        if (dao.capture()?.accountId == accountId) {
            dao.setCapture(SyncCaptureEntity(accountId = null))
        }
    }

    suspend fun pending(accountId: String): List<SyncOutboxEntity> = dao.pending(accountId)

    suspend fun acknowledge(entry: SyncOutboxEntity): Boolean =
        dao.acknowledge(entry.accountId, entry.entity, entry.recordId, entry.generation) == 1

    suspend fun <T> applyWithoutCapture(change: suspend () -> T): T = database.withTransaction {
        val capture = dao.capture()
        if (capture == null || capture.suspended) return@withTransaction change()
        dao.setCapture(capture.copy(suspended = true))
        try {
            change()
        } finally {
            dao.setCapture(capture)
        }
    }
}
