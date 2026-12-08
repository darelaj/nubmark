package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface BuildStageDao {
    @Query("""
        SELECT kits.*,
            COUNT(CASE WHEN build_stages.state = 'DONE' THEN 1 END) AS done,
            COUNT(CASE WHEN build_stages.state != 'SKIPPED' THEN 1 END) AS applicable
        FROM kits
        LEFT JOIN build_stages ON build_stages.kitId = kits.id
        WHERE kits.status = 'BUILDING'
        GROUP BY kits.id
        ORDER BY kits.updatedAt DESC, kits.id
    """)
    fun observeActiveBuilds(): Flow<List<ActiveBuildRow>>

    @Query("SELECT * FROM build_stages WHERE kitId = :kitId ORDER BY position, id")
    fun observeForKit(kitId: UUID): Flow<List<BuildStageEntity>>

    @Query("SELECT * FROM build_stages WHERE kitId = :kitId ORDER BY position, id")
    suspend fun findForKit(kitId: UUID): List<BuildStageEntity>

    @Query("SELECT * FROM build_stages WHERE kitId = :kitId AND id = :stageId")
    suspend fun find(kitId: UUID, stageId: UUID): BuildStageEntity?

    @Insert
    suspend fun insert(stages: List<BuildStageEntity>)

    @Update
    suspend fun update(vararg stages: BuildStageEntity)

    @Delete
    suspend fun delete(stage: BuildStageEntity)

    @Query("DELETE FROM build_stages WHERE id = :id")
    suspend fun deleteById(id: UUID): Int
}

internal data class ActiveBuildRow(@Embedded val kit: KitEntity, val done: Int, val applicable: Int)
