package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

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

    @Query("SELECT * FROM sync_outbox WHERE accountId = :accountId")
    fun observePending(accountId: String): Flow<List<SyncOutboxEntity>>

    @Query(
        """
        SELECT * FROM sync_outbox WHERE accountId = :accountId AND entity = :entity
            AND recordId = :recordId
        """,
    )
    suspend fun find(accountId: String, entity: String, recordId: String): SyncOutboxEntity?

    @Query(
        """
        SELECT item.* FROM sync_outbox AS item
        LEFT JOIN sync_push_leases AS lease
          ON lease.accountId = item.accountId AND lease.entity = item.entity
         AND lease.recordId = item.recordId
        LEFT JOIN sync_inbox AS incoming
          ON incoming.accountId = item.accountId AND incoming.entity = item.entity
         AND incoming.recordId = item.recordId
        WHERE item.accountId = :accountId AND item.entity != 'kitPhoto'
          AND (lease.blocked IS NULL OR lease.blocked = 0)
          AND (incoming.conflict IS NULL OR incoming.conflict = 0)
          AND NOT EXISTS (
              SELECT 1 FROM sync_inbox AS parent
              WHERE parent.accountId = item.accountId AND parent.entity = 'kit'
                AND parent.recordId = item.parentKitId AND parent.conflict = 1
          )
          AND (
              lease.operationId IS NOT NULL OR item.entity != 'kit' OR item.deleted = 1 OR NOT EXISTS (
                  SELECT 1 FROM kits AS kit
                  JOIN sync_remote_revisions AS remoteKit
                    ON remoteKit.accountId = item.accountId AND remoteKit.entity = 'kit'
                   AND remoteKit.recordId = kit.id AND remoteKit.deleted = 0
                  WHERE kit.id = item.recordId AND kit.coverPhotoId IS NOT NULL AND NOT EXISTS (
                      SELECT 1 FROM sync_remote_revisions AS remotePhoto
                      WHERE remotePhoto.accountId = item.accountId AND remotePhoto.entity = 'kitPhoto'
                        AND remotePhoto.recordId = kit.coverPhotoId AND remotePhoto.deleted = 0
                  ) AND NOT EXISTS (
                      SELECT 1 FROM sync_inbox AS review
                      WHERE review.accountId = item.accountId AND review.entity = 'kitPhoto'
                        AND review.recordId = kit.coverPhotoId AND review.keptLocal = 1
                  )
              )
          )
          AND (:retryOnly = 0 OR lease.operationId IS NOT NULL)
        ORDER BY CASE WHEN item.entity = 'kit' THEN 0 ELSE 1 END, item.recordId
        LIMIT 1
        """,
    )
    suspend fun nextForPush(accountId: String, retryOnly: Boolean): SyncOutboxEntity?

    @Query(
        """
        SELECT item.* FROM sync_outbox AS item
        LEFT JOIN sync_push_leases AS lease
          ON lease.accountId = item.accountId AND lease.entity = item.entity
         AND lease.recordId = item.recordId
        LEFT JOIN sync_inbox AS incoming
          ON incoming.accountId = item.accountId AND incoming.entity = item.entity
         AND incoming.recordId = item.recordId
        WHERE item.accountId = :accountId AND item.entity = 'kitPhoto'
          AND (lease.blocked IS NULL OR lease.blocked = 0)
          AND (incoming.conflict IS NULL OR incoming.conflict = 0)
          AND (:retryOnly = 0 OR lease.operationId IS NOT NULL)
          AND NOT EXISTS (
              SELECT 1 FROM sync_inbox AS parent
              WHERE parent.accountId = item.accountId AND parent.entity = 'kit'
                AND parent.recordId = item.parentKitId AND parent.conflict = 1
          )
        ORDER BY item.recordId
        """,
    )
    suspend fun pendingPhotoWrites(accountId: String, retryOnly: Boolean): List<SyncOutboxEntity>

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
