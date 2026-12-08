package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface KitDao {
    @Query("SELECT * FROM kits ORDER BY updatedAt DESC, id")
    fun observeAll(): Flow<List<KitEntity>>

    @Query("SELECT * FROM kits WHERE id = :id")
    suspend fun findById(id: UUID): KitEntity?

    @Query("SELECT * FROM kits WHERE id = :id")
    fun observeById(id: UUID): Flow<KitEntity?>

    @Insert
    suspend fun insert(kit: KitEntity)

    @Update
    suspend fun update(kit: KitEntity)

    @Delete
    suspend fun delete(kit: KitEntity)

    @Query("DELETE FROM kits WHERE id = :id")
    suspend fun deleteById(id: UUID): Int
}
