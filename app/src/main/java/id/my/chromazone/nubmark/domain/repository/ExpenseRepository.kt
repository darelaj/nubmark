package id.my.chromazone.nubmark.domain.repository

import id.my.chromazone.nubmark.domain.model.Expense
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal data class ExpenseInput(
    val category: ExpenseCategory,
    val amount: Long,
    val date: Long,
    val shop: String? = null,
    val note: String? = null,
)

internal interface ExpenseRepository {
    fun observe(kitId: UUID?): Flow<List<Expense>>
    suspend fun insert(kitId: UUID?, input: ExpenseInput, timestamp: Long): Boolean
    suspend fun update(kitId: UUID?, expenseId: UUID, input: ExpenseInput, timestamp: Long): Boolean
    suspend fun delete(kitId: UUID?, expenseId: UUID): Boolean
}
