package id.my.chromazone.nubmark.data.repository

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.Expense
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.ExpenseInput
import id.my.chromazone.nubmark.domain.repository.ExpenseRepository
import java.util.UUID
import kotlinx.coroutines.flow.map

internal class RoomExpenseRepository(private val database: NubmarkDatabase) : ExpenseRepository {
    private val expenses = database.expenses()

    override fun observe(kitId: UUID?) = expenses.observeLedger(kitId).map { rows ->
        rows.map { row ->
            val expense = row.expense
            Expense(
                expense.id, expense.kitId, row.kitName, expense.category, expense.amount, expense.date,
                expense.shop, expense.note,
            )
        }
    }

    override suspend fun insert(kitId: UUID?, input: ExpenseInput, timestamp: Long): Boolean =
        database.withTransaction {
            if (kitId != null) {
                val kit = database.kits().findById(kitId) ?: return@withTransaction false
                if (kit.status == KitStatus.WISHLIST) return@withTransaction false
            }
            expenses.insert(
                ExpenseEntity(
                    id = UUID.randomUUID(),
                    kitId = kitId,
                    category = input.category,
                    amount = input.amount,
                    date = input.date,
                    shop = input.shop,
                    note = input.note,
                    createdAt = timestamp,
                    updatedAt = timestamp,
                ),
            )
            true
        }

    override suspend fun update(kitId: UUID?, expenseId: UUID, input: ExpenseInput, timestamp: Long): Boolean =
        database.withTransaction {
            val saved = expenses.findById(expenseId) ?: return@withTransaction false
            if ((kitId != null && saved.kitId != kitId) || saved.category == ExpenseCategory.KIT) {
                return@withTransaction false
            }
            expenses.update(
                saved.copy(
                    category = input.category,
                    amount = input.amount,
                    date = input.date,
                    shop = input.shop,
                    note = input.note,
                    updatedAt = maxOf(saved.updatedAt, timestamp),
                ),
            )
            true
        }

    override suspend fun delete(kitId: UUID?, expenseId: UUID): Boolean = database.withTransaction {
        val saved = expenses.findById(expenseId) ?: return@withTransaction false
        if ((kitId != null && saved.kitId != kitId) || (saved.kitId != null && saved.category == ExpenseCategory.KIT)) {
            return@withTransaction false
        }
        expenses.delete(saved)
        true
    }
}
