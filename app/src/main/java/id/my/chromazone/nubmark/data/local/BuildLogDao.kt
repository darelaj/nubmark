package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface BuildLogDao {
    @Query("SELECT * FROM build_logs WHERE kitId = :kitId ORDER BY loggedAt DESC, createdAt DESC, id")
    fun observeForKit(kitId: UUID): Flow<List<BuildLogEntity>>

    @Query("SELECT * FROM build_logs WHERE kitId = :kitId AND id = :entryId")
    suspend fun find(kitId: UUID, entryId: UUID): BuildLogEntity?

    @Insert
    suspend fun insert(entry: BuildLogEntity)

    @Update
    suspend fun update(entry: BuildLogEntity)

    @Delete
    suspend fun delete(entry: BuildLogEntity)

    @Query("DELETE FROM build_logs WHERE id = :id")
    suspend fun deleteById(id: UUID): Int
}
