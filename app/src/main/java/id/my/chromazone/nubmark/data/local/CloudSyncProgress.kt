package id.my.chromazone.nubmark.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "sync_push_leases",
    primaryKeys = ["accountId", "entity", "recordId"],
)
internal data class SyncPushLease(
    val accountId: String,
    val entity: String,
    val recordId: String,
    val operationId: String,
    val generation: Long,
    val deleted: Boolean,
    val payload: String,
    @ColumnInfo(defaultValue = "0") val blocked: Boolean = false,
)

@Entity(
    tableName = "sync_remote_revisions",
    primaryKeys = ["accountId", "entity", "recordId"],
)
internal data class SyncRemoteRevision(
    val accountId: String,
    val entity: String,
    val recordId: String,
    val revision: Long,
    val deleted: Boolean,
)

@Entity(tableName = "sync_server_cursors")
internal data class SyncServerCursor(
    @PrimaryKey val accountId: String,
    val cursor: String?,
)

@Dao
internal interface CloudSyncProgressDao {
    @Query(
        """
        SELECT * FROM sync_push_leases
        WHERE accountId = :accountId AND entity = :entity AND recordId = :recordId
        """,
    )
    suspend fun lease(accountId: String, entity: String, recordId: String): SyncPushLease?

    @Query(
        """
        SELECT lease.* FROM sync_push_leases AS lease
        WHERE lease.accountId = :accountId AND lease.blocked = 1 AND NOT EXISTS (
            SELECT 1 FROM sync_inbox AS entry
            WHERE entry.accountId = lease.accountId AND entry.entity = lease.entity
              AND entry.recordId = lease.recordId AND entry.keptLocal = 1
        )
        ORDER BY lease.entity, lease.recordId LIMIT 50
        """,
    )
    fun observeBlocked(accountId: String): Flow<List<SyncPushLease>>

    @Insert
    suspend fun insertLease(lease: SyncPushLease)

    @Delete
    suspend fun deleteLease(lease: SyncPushLease)

    @Query(
        """
        UPDATE sync_push_leases SET blocked = 1
        WHERE accountId = :accountId AND entity = :entity AND recordId = :recordId
            AND operationId = :operationId
        """,
    )
    suspend fun blockLease(accountId: String, entity: String, recordId: String, operationId: String)

    @Query(
        """
        SELECT * FROM sync_remote_revisions
        WHERE accountId = :accountId AND entity = :entity AND recordId = :recordId
        """,
    )
    suspend fun remoteRevision(accountId: String, entity: String, recordId: String): SyncRemoteRevision?

    @Upsert
    suspend fun saveRemoteRevision(revision: SyncRemoteRevision)

    @Query("SELECT cursor FROM sync_server_cursors WHERE accountId = :accountId")
    suspend fun cursor(accountId: String): String?

    @Upsert
    suspend fun saveCursor(cursor: SyncServerCursor)
}

internal class RoomCloudSyncProgress(private val database: NubmarkDatabase) {
    private val progress = database.cloudSyncProgress()
    private val outbox = database.cloudOutbox()
    private val capture = RoomCloudOutbox(database)

    suspend fun cursor(accountId: String): String? = progress.cursor(accountId)

    suspend fun remoteRevision(accountId: String, entity: String, recordId: String): SyncRemoteRevision? =
        progress.remoteRevision(accountId, entity, recordId)

    suspend fun freeze(
        entry: SyncOutboxEntity,
        operationId: String,
        payload: String,
    ): SyncPushLease? = database.withTransaction {
        if (outbox.capture()?.accountId != entry.accountId) return@withTransaction null
        progress.lease(entry.accountId, entry.entity, entry.recordId)?.let { return@withTransaction it }
        val pending = outbox.find(entry.accountId, entry.entity, entry.recordId)
        if (pending != entry) return@withTransaction null
        val lease = SyncPushLease(
            entry.accountId, entry.entity, entry.recordId, operationId,
            entry.generation, entry.deleted, payload,
        )
        progress.insertLease(lease)
        lease
    }

    suspend fun acceptReceipt(
        lease: SyncPushLease,
        revision: Long,
        retainEntry: Boolean = false,
    ): Boolean = database.withTransaction {
        require(revision > 0)
        val stored = progress.lease(lease.accountId, lease.entity, lease.recordId)
        if (stored != lease) return@withTransaction false
        saveRevision(
            SyncRemoteRevision(lease.accountId, lease.entity, lease.recordId, revision, lease.deleted),
        )
        if (!retainEntry) outbox.acknowledge(lease.accountId, lease.entity, lease.recordId, lease.generation)
        progress.deleteLease(lease)
        true
    }

    suspend fun settleKnownDeletion(entry: SyncOutboxEntity, revision: Long) = database.withTransaction {
        require(entry.deleted && revision > 0)
        saveRevision(SyncRemoteRevision(entry.accountId, entry.entity, entry.recordId, revision, true))
        progress.lease(entry.accountId, entry.entity, entry.recordId)?.let { progress.deleteLease(it) }
        outbox.acknowledge(entry.accountId, entry.entity, entry.recordId, entry.generation)
    }

    suspend fun block(lease: SyncPushLease) {
        progress.blockLease(lease.accountId, lease.entity, lease.recordId, lease.operationId)
    }

    suspend fun <T> applyPage(
        accountId: String,
        expectedCursor: String?,
        nextCursor: String?,
        apply: suspend () -> T,
    ): Boolean = database.withTransaction {
        if (outbox.capture()?.accountId != accountId || progress.cursor(accountId) != expectedCursor) {
            return@withTransaction false
        }
        capture.applyWithoutCapture { apply() }
        progress.saveCursor(SyncServerCursor(accountId, nextCursor))
        true
    }

    suspend fun saveRevision(revision: SyncRemoteRevision) = database.withTransaction {
        val current = progress.remoteRevision(revision.accountId, revision.entity, revision.recordId)
        if (current == null || current.revision < revision.revision) {
            progress.saveRemoteRevision(revision)
        }
    }
}
