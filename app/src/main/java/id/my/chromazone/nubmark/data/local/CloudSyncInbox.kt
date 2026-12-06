package id.my.chromazone.nubmark.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "sync_inbox",
    primaryKeys = ["accountId", "entity", "recordId"],
)
internal data class SyncIncoming(
    val accountId: String,
    val entity: String,
    val recordId: String,
    val revision: Long,
    val body: String,
    val conflict: Boolean = false,
    @ColumnInfo(defaultValue = "0") val keptLocal: Boolean = false,
)

@Dao
internal interface CloudSyncInboxDao {
    @Query(
        """
        SELECT * FROM sync_inbox
        WHERE accountId = :accountId AND entity = :entity AND recordId = :recordId
        """,
    )
    suspend fun find(accountId: String, entity: String, recordId: String): SyncIncoming?

    @Query(
        """
        SELECT * FROM sync_inbox WHERE accountId = :accountId AND conflict = 0
        ORDER BY CASE entity WHEN 'kit' THEN 0 WHEN 'kitPhoto' THEN 2 ELSE 1 END, recordId
        """,
    )
    suspend fun pending(accountId: String): List<SyncIncoming>

    @Query(
        """
        SELECT * FROM sync_inbox WHERE accountId = :accountId AND conflict = 1 AND keptLocal = 0
        ORDER BY entity, recordId LIMIT 50
        """,
    )
    fun observeConflicts(accountId: String): Flow<List<SyncIncoming>>

    @Query(
        """
        SELECT CASE :entity
            WHEN 'buildStage' THEN (SELECT kitId FROM build_stages WHERE id = :recordId)
            WHEN 'buildLogEntry' THEN (SELECT kitId FROM build_logs WHERE id = :recordId)
            WHEN 'buildSession' THEN (SELECT kitId FROM build_sessions WHERE id = :recordId)
            WHEN 'expense' THEN (SELECT kitId FROM expenses WHERE id = :recordId)
            WHEN 'kitPhoto' THEN (SELECT kitId FROM kit_photos WHERE id = :recordId)
        END
        """,
    )
    suspend fun parentKit(entity: String, recordId: String): String?

    @Query(
        """
        SELECT * FROM sync_inbox WHERE accountId = :accountId AND entity = 'kitPhoto' AND conflict = 0
        ORDER BY recordId
        """,
    )
    suspend fun pendingPhotos(accountId: String): List<SyncIncoming>

    @Upsert
    suspend fun save(change: SyncIncoming)

    @Delete
    suspend fun remove(change: SyncIncoming)
}
