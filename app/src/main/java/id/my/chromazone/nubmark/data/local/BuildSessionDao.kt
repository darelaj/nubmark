package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface BuildSessionDao {
    @Query("SELECT * FROM build_sessions WHERE kitId = :kitId ORDER BY endedAt DESC, id")
    fun observeForKit(kitId: UUID): Flow<List<BuildSessionEntity>>

    @Query("SELECT durationMs FROM build_sessions")
    fun observeDurations(): Flow<List<Long>>

    @Query("SELECT * FROM build_sessions WHERE id = :id")
    suspend fun find(id: UUID): BuildSessionEntity?

    @Insert
    suspend fun insert(session: BuildSessionEntity)

    @Query("DELETE FROM build_sessions WHERE id = :id")
    suspend fun deleteById(id: UUID): Int
    @Update
    suspend fun update(session: BuildSessionEntity)
}
