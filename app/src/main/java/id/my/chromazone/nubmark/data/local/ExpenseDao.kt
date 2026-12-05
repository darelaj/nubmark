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
internal interface ExpenseDao {
    @Query("""
        SELECT expenses.*, kits.name AS kitName
        FROM expenses LEFT JOIN kits ON kits.id = expenses.kitId
        WHERE :kitId IS NULL OR expenses.kitId = :kitId
        ORDER BY expenses.date DESC, expenses.createdAt DESC, expenses.id
    """)
    fun observeLedger(kitId: UUID?): Flow<List<ExpenseLedgerRow>>

    @Insert
    suspend fun insert(expense: ExpenseEntity)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun findById(id: UUID): ExpenseEntity?

    @Query("""
        SELECT * FROM expenses WHERE kitId = :kitId AND category = 'KIT'
        ORDER BY createdAt, id LIMIT 1
    """)
    suspend fun findKitPurchase(kitId: UUID): ExpenseEntity?

    @Update
    suspend fun update(expense: ExpenseEntity)

    @Delete
    suspend fun delete(expense: ExpenseEntity)

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE kitId = :kitId")
    fun observeKitSpend(kitId: UUID): Flow<Long>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses")
    fun observeTotalSpend(): Flow<Long>
}

internal data class ExpenseLedgerRow(@Embedded val expense: ExpenseEntity, val kitName: String?)
