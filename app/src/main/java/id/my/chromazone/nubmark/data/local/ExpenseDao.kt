package id.my.chromazone.nubmark.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
internal interface ExpenseDao {
    @Insert
    suspend fun insert(expense: ExpenseEntity)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun findById(id: UUID): ExpenseEntity?

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE kitId = :kitId")
    fun observeKitSpend(kitId: UUID): Flow<Long>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses")
    fun observeTotalSpend(): Flow<Long>
}
