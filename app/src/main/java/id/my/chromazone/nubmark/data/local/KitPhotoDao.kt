package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface KitPhotoDao {
    @Query("SELECT * FROM kit_photos WHERE kitId = :kitId ORDER BY createdAt DESC, id")
    fun observeForKit(kitId: UUID): Flow<List<KitPhotoEntity>>

    @Query("SELECT * FROM kit_photos WHERE kitId = :kitId AND id = :photoId")
    suspend fun find(kitId: UUID, photoId: UUID): KitPhotoEntity?

    @Query("SELECT * FROM kit_photos WHERE id = :photoId")
    suspend fun findById(photoId: UUID): KitPhotoEntity?

    @Query("SELECT id FROM kit_photos WHERE kitId = :kitId ORDER BY createdAt DESC, id LIMIT 1")
    suspend fun latestId(kitId: UUID): UUID?

    @Query("SELECT id FROM kit_photos")
    suspend fun allIds(): List<UUID>

    @Insert
    suspend fun insert(photo: KitPhotoEntity)

    @Update
    suspend fun update(photo: KitPhotoEntity)

    @Delete
    suspend fun delete(photo: KitPhotoEntity)
}
