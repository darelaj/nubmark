package id.my.chromazone.nubmark.domain.model

import java.util.UUID

internal enum class ExpenseCategory { KIT, PAINT, TOOL, OTHER }

internal data class Expense(
    val id: UUID,
    val kitId: UUID?,
    val kitName: String?,
    val category: ExpenseCategory,
    val amount: Long,
    val date: Long,
    val shop: String?,
    val note: String?,
)
