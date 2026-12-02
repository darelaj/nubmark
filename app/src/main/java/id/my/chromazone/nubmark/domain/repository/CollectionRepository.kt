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

internal interface CollectionRepository {
    fun observeKits(): Flow<List<Kit>>
    suspend fun findKit(id: UUID): Kit?
    fun observeKitSpend(id: UUID): Flow<Long>
    fun observeTotalSpend(): Flow<Long>

    suspend fun addKit(kit: Kit, purchase: PurchaseExpense?)

    // Verify the source status and record the purchase in the same transaction.
    suspend fun purchaseWishlistKit(
        id: UUID,
        updatedAt: Long,
        purchase: PurchaseExpense?,
    ): WishlistPurchaseResult
}
