package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.domain.repository.KitEditRecord
import id.my.chromazone.nubmark.domain.repository.PurchaseExpense
import id.my.chromazone.nubmark.domain.repository.WishlistPurchaseResult
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal data class KitInput(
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

internal data class HomeSummary(
    val totalOwned: Int,
    val statusCounts: Map<KitStatus, Int>,
    val recentKits: List<Kit>,
    val featuredPhotoId: UUID? = null,
)

internal class CollectionUseCases(
    private val repository: CollectionRepository,
    private val clock: Clock,
) {
    fun observeCollection(): Flow<KitCollection> = repository.observeKits().map { kits ->
        val (wishlist, owned) = kits.partition { it.status == KitStatus.WISHLIST }
        KitCollection(owned = owned, wishlist = wishlist)
    }

    fun observeHomeSummary(): Flow<HomeSummary> = observeCollection().map { (owned) ->
        HomeSummary(
            totalOwned = owned.size,
            statusCounts = owned.groupingBy(Kit::status).eachCount(),
            recentKits = owned.take(3),
            featuredPhotoId = owned.firstNotNullOfOrNull(Kit::coverPhotoId),
        )
    }

    fun observeOwnedKit(id: UUID): Flow<Kit?> = repository.observeKit(id).map { kit ->
        kit?.takeUnless { it.status == KitStatus.WISHLIST }
    }

    suspend fun findKit(id: UUID): Kit? = repository.findKit(id)

    fun observeKitSpend(id: UUID): Flow<Long> = repository.observeKitSpend(id)

    fun observeTotalSpend(): Flow<Long> = repository.observeTotalSpend()

    suspend fun createKit(input: KitInput): UUID {
        require(input.status == KitStatus.WISHLIST || input.status == KitStatus.BACKLOG) {
            "New kits must start in Wishlist or Backlog."
        }
        val now = clock.millis()
        val kit = input.toKit(UUID.randomUUID(), createdAt = now, updatedAt = now)
        repository.addKit(kit, input.purchase?.toExpense(now))
        return kit.id
    }

    suspend fun findKitForEdit(id: UUID): KitEditRecord? = repository.findKitForEdit(id)

    suspend fun editKit(id: UUID, input: KitInput): Boolean {
        val existing = repository.findKitForEdit(id) ?: return false
        if (existing.kit.status != input.status) return false
        val now = clock.millis()
        val kit = input.toKit(id, createdAt = existing.kit.createdAt, updatedAt = now)
        val purchase = input.purchase?.let {
            val date = it.purchasedAt ?: existing.purchase?.date?.let(Instant::ofEpochMilli)
            it.copy(purchasedAt = date).toExpense(now)
        }
        return repository.updateKit(kit, purchase)
    }

    suspend fun removeKit(id: UUID): Boolean = repository.removeKit(id)

    suspend fun purchaseWishlistKit(
        id: UUID,
        purchase: PurchaseDetails? = null,
    ): WishlistPurchaseResult {
        val now = clock.millis()
        return repository.purchaseWishlistKit(id, now, purchase?.toExpense(now))
    }
}

private fun KitInput.toKit(id: UUID, createdAt: Long, updatedAt: Long): Kit {
    val trimmedName = name.trim()
    require(trimmedName.isNotEmpty()) { "Kit name is required." }
    require(purchase == null || status != KitStatus.WISHLIST) {
        "Only an owned kit can have a purchase."
    }
    require(targetPrice == null || status == KitStatus.WISHLIST && targetPrice >= 0) {
        "A target price must be nonnegative and belongs to a wishlist kit."
    }
    return Kit(
        id = id,
        name = trimmedName,
        grade = grade,
        status = status,
        scale = scale.trimmedOrNull(),
        series = series.trimmedOrNull(),
        notes = notes.trimmedOrNull(),
        targetPrice = targetPrice,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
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
