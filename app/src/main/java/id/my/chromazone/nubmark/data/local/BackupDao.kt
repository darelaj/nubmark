package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
internal interface BackupDao {
    @Query("SELECT * FROM kits ORDER BY id")
    suspend fun kits(): List<KitEntity>

    @Query("SELECT * FROM build_stages ORDER BY id")
    suspend fun stages(): List<BuildStageEntity>

    @Query("SELECT * FROM build_logs ORDER BY id")
    suspend fun journal(): List<BuildLogEntity>

    @Query("SELECT * FROM build_sessions ORDER BY id")
    suspend fun sessions(): List<BuildSessionEntity>

    @Query("SELECT * FROM expenses ORDER BY id")
    suspend fun expenses(): List<ExpenseEntity>

    @Query("SELECT * FROM kit_photos ORDER BY id")
    suspend fun photos(): List<KitPhotoEntity>

    @Query("DELETE FROM expenses")
    suspend fun clearExpenses()

    @Query("DELETE FROM kits")
    suspend fun clearKits()

    @Insert
    suspend fun insertKits(rows: List<KitEntity>)

    @Insert
    suspend fun insertStages(rows: List<BuildStageEntity>)

    @Insert
    suspend fun insertJournal(rows: List<BuildLogEntity>)

    @Insert
    suspend fun insertSessions(rows: List<BuildSessionEntity>)

    @Insert
    suspend fun insertExpenses(rows: List<ExpenseEntity>)

    @Insert
    suspend fun insertPhotos(rows: List<KitPhotoEntity>)
}
