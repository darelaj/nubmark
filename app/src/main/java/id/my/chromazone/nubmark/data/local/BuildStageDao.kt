package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface BuildStageDao {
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
}
