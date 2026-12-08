package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.timer.BuildSessionRepository
import java.math.BigInteger
import kotlinx.coroutines.flow.combine

internal data class StatisticsTotals(
    val spending: BigInteger = BigInteger.ZERO,
    val durationMs: BigInteger = BigInteger.ZERO,
    val sessions: Int = 0,
)

internal data class CollectionStatistics(
    val ownedCount: Int,
    val byStatus: Map<KitStatus, Int>,
    val byGrade: Map<KitGrade, Int>,
    val totals: StatisticsTotals,
)

internal class StatisticsUseCases(
    private val collection: CollectionRepository,
    private val sessions: BuildSessionRepository,
    private val expenses: ExpenseUseCases,
) {
    fun observeTotals() = combine(expenses.observe(null), sessions.observeDurations()) { ledger, durations ->
        StatisticsTotals(
            spending = ledger.total,
            durationMs = durations.fold(BigInteger.ZERO) { sum, duration -> sum + BigInteger.valueOf(duration) },
            sessions = durations.size,
        )
    }

    fun observeCollection() = combine(collection.observeKits(), observeTotals(), ::summarizeCollection)
}

internal fun summarizeCollection(kits: List<Kit>, totals: StatisticsTotals): CollectionStatistics {
    val owned = kits.filter { it.status != KitStatus.WISHLIST }
    return CollectionStatistics(
        ownedCount = owned.size,
        byStatus = owned.groupingBy(Kit::status).eachCount(),
        byGrade = owned.groupingBy(Kit::grade).eachCount(),
        totals = totals,
    )
}
