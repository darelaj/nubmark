package id.my.chromazone.nubmark.domain.repository

import id.my.chromazone.nubmark.domain.model.Kit
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal data class PurchaseExpense(
    val id: UUID,
    val amount: Long,
    val date: Long,
    val shop: String?,
    val recordedAt: Long,
)

internal enum class WishlistPurchaseResult { MOVED, NOT_FOUND, NOT_ON_WISHLIST }

internal data class KitEditRecord(val kit: Kit, val purchase: PurchaseExpense?)

internal interface CollectionRepository {
    /** Kits ordered by last update, newest first, with a stable ID tie-breaker. */
    fun observeKits(): Flow<List<Kit>>
    fun observeKit(id: UUID): Flow<Kit?>
    suspend fun findKit(id: UUID): Kit?
    fun observeKitSpend(id: UUID): Flow<Long>
    fun observeTotalSpend(): Flow<Long>

    suspend fun addKit(kit: Kit, purchase: PurchaseExpense?)
    suspend fun findKitForEdit(id: UUID): KitEditRecord?
    suspend fun updateKit(kit: Kit, purchase: PurchaseExpense?): Boolean
    suspend fun removeKit(id: UUID): Boolean

    // Verify the source status and record the purchase in the same transaction.
    suspend fun purchaseWishlistKit(
        id: UUID,
        updatedAt: Long,
        purchase: PurchaseExpense?,
    ): WishlistPurchaseResult
}
