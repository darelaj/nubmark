package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.Expense
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.repository.ExpenseInput
import id.my.chromazone.nubmark.domain.repository.ExpenseRepository
import java.math.BigInteger
import java.time.Clock
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.map

internal const val MAX_EXPENSE_SHOP_LENGTH = 120
internal const val MAX_EXPENSE_NOTE_LENGTH = 2_000

internal data class ExpenseLedger(val entries: List<Expense>) {
    val total: BigInteger = entries.fold(BigInteger.ZERO) { sum, entry -> sum + BigInteger.valueOf(entry.amount) }
}

internal class ExpenseUseCases(
    private val repository: ExpenseRepository,
    private val clock: Clock,
) {
    fun observe(kitId: UUID?) = repository.observe(kitId).map(::ExpenseLedger)

    fun today(): Long = clock.instant().atZone(ZoneId.systemDefault()).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    suspend fun save(kitId: UUID?, expenseId: UUID?, input: ExpenseInput): Boolean {
        val shop = input.shop?.trim()?.ifEmpty { null }
        val note = input.note?.trim()?.ifEmpty { null }
        if (input.category == ExpenseCategory.KIT || input.amount <= 0 ||
            (shop?.length ?: 0) > MAX_EXPENSE_SHOP_LENGTH || (note?.length ?: 0) > MAX_EXPENSE_NOTE_LENGTH
        ) return false

        val clean = input.copy(shop = shop, note = note)
        val now = clock.millis()
        return if (expenseId == null) repository.insert(kitId, clean, now)
        else repository.update(kitId, expenseId, clean, now)
    }

    suspend fun remove(kitId: UUID?, expenseId: UUID): Boolean = repository.delete(kitId, expenseId)
}
