package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.domain.repository.KitEditRecord
import id.my.chromazone.nubmark.domain.repository.PurchaseExpense
import id.my.chromazone.nubmark.domain.repository.WishlistPurchaseResult
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSummaryTest {
    @Test
    fun emptyAndWishlistOnlyCollectionsHaveTheSameSummary() {
        val empty = HomeSummary(0, emptyMap(), emptyList())
        assertEquals(empty, summary())
        assertEquals(empty, summary(kit(KitStatus.WISHLIST, 1)))
    }

    @Test
    fun aSmallCollectionReturnsOnlyAvailableOwnedKits() {
        val wishlist = kit(KitStatus.WISHLIST, 3)
        val completed = kit(KitStatus.COMPLETED, 2)
        val backlog = kit(KitStatus.BACKLOG, 1)
        assertEquals(
            HomeSummary(
                totalOwned = 2,
                statusCounts = mapOf(KitStatus.COMPLETED to 1, KitStatus.BACKLOG to 1),
                recentKits = listOf(completed, backlog),
            ),
            summary(wishlist, completed, backlog),
        )
    }

    @Test
    fun countsIncludeOwnedKitsOlderThanTheRecentList() {
        val wishlist = kit(KitStatus.WISHLIST, 5)
        val completed = kit(KitStatus.COMPLETED, 4)
        val building = kit(KitStatus.BUILDING, 3)
        val backlog = kit(KitStatus.BACKLOG, 2)
        val older = kit(KitStatus.BACKLOG, 1)
        assertEquals(
            HomeSummary(
                totalOwned = 4,
                statusCounts = mapOf(KitStatus.COMPLETED to 1, KitStatus.BUILDING to 1, KitStatus.BACKLOG to 2),
                recentKits = listOf(completed, building, backlog),
            ),
            summary(wishlist, completed, building, backlog, older),
        )
    }

    @Test
    fun featuredPhotoIsTheMostRecentOwnedCover() {
        val wishlist = kit(KitStatus.WISHLIST, 4).copy(coverPhotoId = UUID(1, 4))
        val withoutPhoto = kit(KitStatus.BACKLOG, 3)
        val newest = kit(KitStatus.BUILDING, 2).copy(coverPhotoId = UUID(1, 2))
        val older = kit(KitStatus.COMPLETED, 1).copy(coverPhotoId = UUID(1, 1))
        assertEquals(UUID(1, 2), summary(wishlist, withoutPhoto, newest, older).featuredPhotoId)
    }

    private fun summary(vararg kits: Kit) = runBlocking {
        CollectionUseCases(OrderedKits(kits.toList()), Clock.systemUTC()).observeHomeSummary().first()
    }

    private fun kit(status: KitStatus, updatedAt: Long) = Kit(
        id = UUID(0, updatedAt),
        name = "Test kit",
        grade = KitGrade.HG,
        status = status,
        createdAt = updatedAt,
        updatedAt = updatedAt,
    )

    private class OrderedKits(private val kits: List<Kit>) : CollectionRepository {
        override fun observeKits() = flowOf(kits)
        override fun observeKit(id: UUID) = error("Unexpected read")
        override suspend fun findKit(id: UUID): Kit? = error("Unexpected read")
        override fun observeKitSpend(id: UUID) = error("Unexpected read")
        override fun observeTotalSpend() = error("Unexpected read")
        override suspend fun findKitForEdit(id: UUID): KitEditRecord? = error("Unexpected read")
        override suspend fun addKit(kit: Kit, purchase: PurchaseExpense?) = error("Unexpected write")
        override suspend fun updateKit(kit: Kit, purchase: PurchaseExpense?): Boolean = error("Unexpected write")
        override suspend fun removeKit(id: UUID): Boolean = error("Unexpected write")
        override suspend fun purchaseWishlistKit(
            id: UUID,
            updatedAt: Long,
            purchase: PurchaseExpense?,
        ): WishlistPurchaseResult = error("Unexpected write")
    }
}
