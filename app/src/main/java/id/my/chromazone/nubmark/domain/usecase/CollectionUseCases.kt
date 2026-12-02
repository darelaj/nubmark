package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.domain.repository.PurchaseExpense
import id.my.chromazone.nubmark.domain.repository.WishlistPurchaseResult
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal data class NewKit(
    val name: String,
    val grade: KitGrade,
    val status: KitStatus,
    val scale: String? = null,
    val series: String? = null,
    val notes: String? = null,
    val targetPrice: Long? = null,
    val purchase: PurchaseDetails? = null,
)

internal data class PurchaseDetails(
    val amount: Long,
    val shop: String? = null,
    val purchasedAt: Instant? = null,
)

internal data class KitCollection(val owned: List<Kit>, val wishlist: List<Kit>)

internal class CollectionUseCases(
    private val repository: CollectionRepository,
    private val clock: Clock,
) {
    fun observeCollection(): Flow<KitCollection> = repository.observeKits().map { kits ->
        val (wishlist, owned) = kits.partition { it.status == KitStatus.WISHLIST }
        KitCollection(owned = owned, wishlist = wishlist)
    }

    suspend fun findKit(id: UUID): Kit? = repository.findKit(id)

    fun observeKitSpend(id: UUID): Flow<Long> = repository.observeKitSpend(id)

    fun observeTotalSpend(): Flow<Long> = repository.observeTotalSpend()

    suspend fun createKit(input: NewKit): UUID {
        val name = input.name.trim()
        require(name.isNotEmpty()) { "Kit name is required." }
        require(input.status == KitStatus.WISHLIST || input.status == KitStatus.BACKLOG) {
            "New kits must start in Wishlist or Backlog."
        }
        require(input.purchase == null || input.status == KitStatus.BACKLOG) {
            "Only an owned kit can have a purchase."
        }
        require(input.targetPrice == null || input.status == KitStatus.WISHLIST && input.targetPrice >= 0) {
            "A target price must be nonnegative and belongs to a wishlist kit."
        }

        val now = clock.millis()
        val kit = Kit(
            id = UUID.randomUUID(),
            name = name,
            grade = input.grade,
            status = input.status,
            scale = input.scale.trimmedOrNull(),
            series = input.series.trimmedOrNull(),
            notes = input.notes.trimmedOrNull(),
            targetPrice = input.targetPrice,
            createdAt = now,
            updatedAt = now,
        )
        repository.addKit(kit, input.purchase?.toExpense(now))
        return kit.id
    }

    suspend fun purchaseWishlistKit(
        id: UUID,
        purchase: PurchaseDetails? = null,
    ): WishlistPurchaseResult {
        val now = clock.millis()
        return repository.purchaseWishlistKit(id, now, purchase?.toExpense(now))
    }
}

private fun PurchaseDetails.toExpense(now: Long): PurchaseExpense {
    require(amount >= 0) { "Purchase amount must be nonnegative." }
    return PurchaseExpense(
        id = UUID.randomUUID(),
        amount = amount,
        date = purchasedAt?.toEpochMilli() ?: now,
        shop = shop.trimmedOrNull(),
        recordedAt = now,
    )
}

private fun String?.trimmedOrNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)
