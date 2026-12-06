package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(tableName = "sync_capture")
internal data class SyncCaptureEntity(
    @PrimaryKey val id: Int = 1,
    val accountId: String?,
    val suspended: Boolean = false,
)

@Entity(
    tableName = "sync_outbox",
    primaryKeys = ["accountId", "entity", "recordId"],
)
internal data class SyncOutboxEntity(
    val accountId: String,
    val entity: String,
    val recordId: String,
    val parentKitId: String?,
    val deleted: Boolean,
    val generation: Long,
)

@Dao
internal interface CloudOutboxDao {
    @Query("SELECT * FROM sync_capture WHERE id = 1")
    suspend fun capture(): SyncCaptureEntity?

    @Upsert
    suspend fun setCapture(capture: SyncCaptureEntity)

    @Query(
        """
        SELECT * FROM sync_outbox WHERE accountId = :accountId
        ORDER BY CASE entity WHEN 'kit' THEN 0 WHEN 'kitPhoto' THEN 2 ELSE 1 END, recordId
        """,
    )
    suspend fun pending(accountId: String): List<SyncOutboxEntity>

    @Query(
        """
        SELECT * FROM sync_outbox WHERE accountId = :accountId AND entity = :entity
            AND recordId = :recordId
        """,
    )
    suspend fun find(accountId: String, entity: String, recordId: String): SyncOutboxEntity?

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM sync_outbox
            WHERE accountId = :accountId AND parentKitId = :parent AND deleted = 0
        )
        """,
    )
    suspend fun hasPendingChildren(accountId: String, parent: String): Boolean

    @Query(
        """
        DELETE FROM sync_outbox
        WHERE accountId = :accountId AND entity = :entity AND recordId = :recordId
          AND generation = :generation
        """,
    )
    suspend fun acknowledge(accountId: String, entity: String, recordId: String, generation: Long): Int
}
