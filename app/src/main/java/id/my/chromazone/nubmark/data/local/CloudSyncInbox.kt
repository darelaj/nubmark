package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert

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

    @Upsert
    suspend fun save(change: SyncIncoming)

    @Delete
    suspend fun remove(change: SyncIncoming)
}
