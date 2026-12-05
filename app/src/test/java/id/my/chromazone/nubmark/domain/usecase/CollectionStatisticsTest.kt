package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.math.BigInteger
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionStatisticsTest {
    @Test
    fun aWishlistOnlyCollectionHasNoOwnedGradesOrStatuses() {
        val totals = StatisticsTotals(spending = BigInteger.valueOf(15_000))
        val statistics = summarizeCollection(listOf(kit(1, KitGrade.PG, KitStatus.WISHLIST)), totals)

        assertEquals(0, statistics.ownedCount)
        assertTrue(statistics.byStatus.isEmpty())
        assertTrue(statistics.byGrade.isEmpty())
        assertEquals(totals, statistics.totals)
    }

    @Test
    fun ownedStatusesAndGradesReconcileWithTheOwnedCount() {
        val kits = listOf(
            kit(1, KitGrade.HG, KitStatus.BACKLOG),
            kit(2, KitGrade.HG, KitStatus.BUILDING),
            kit(3, KitGrade.MG, KitStatus.COMPLETED),
            kit(4, KitGrade.PG, KitStatus.WISHLIST),
        )
        val totals = StatisticsTotals(BigInteger.valueOf(120_000), BigInteger.valueOf(2_700_000), 1)
        val statistics = summarizeCollection(kits, totals)

        assertEquals(3, statistics.ownedCount)
        assertEquals(
            mapOf(KitStatus.BACKLOG to 1, KitStatus.BUILDING to 1, KitStatus.COMPLETED to 1),
            statistics.byStatus,
        )
        assertEquals(mapOf(KitGrade.HG to 2, KitGrade.MG to 1), statistics.byGrade)
        assertEquals(totals, statistics.totals)
    }

    private fun kit(id: Long, grade: KitGrade, status: KitStatus) =
        Kit(UUID(0, id), "Test kit", grade, status = status, createdAt = 0, updatedAt = 0)
}
