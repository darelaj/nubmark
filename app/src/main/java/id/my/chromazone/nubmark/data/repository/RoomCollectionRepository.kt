package id.my.chromazone.nubmark.data.repository

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.domain.repository.KitEditRecord
import id.my.chromazone.nubmark.domain.repository.PurchaseExpense
import id.my.chromazone.nubmark.domain.repository.WishlistPurchaseResult
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomCollectionRepository(private val database: NubmarkDatabase) :
    CollectionRepository {
    private val kits = database.kits()
    private val expenses = database.expenses()

    override fun observeKits(): Flow<List<Kit>> =
        kits.observeAll().map { rows -> rows.map(KitEntity::toDomain) }

    override fun observeKit(id: UUID): Flow<Kit?> =
        kits.observeById(id).map { it?.toDomain() }

    override suspend fun findKit(id: UUID): Kit? = kits.findById(id)?.toDomain()

    override fun observeKitSpend(id: UUID): Flow<Long> = expenses.observeKitSpend(id)

    override fun observeTotalSpend(): Flow<Long> = expenses.observeTotalSpend()

    override suspend fun addKit(kit: Kit, purchase: PurchaseExpense?) {
        database.withTransaction {
            kits.insert(kit.toEntity())
            if (purchase != null) expenses.insert(purchase.toEntity(kit.id))
        }
    }

    override suspend fun findKitForEdit(id: UUID): KitEditRecord? = database.withTransaction {
        val kit = kits.findById(id) ?: return@withTransaction null
        val purchase = expenses.findKitPurchase(id)?.let {
            PurchaseExpense(it.id, it.amount, it.date, it.shop, it.createdAt)
        }
        KitEditRecord(kit.toDomain(), purchase)
    }

    override suspend fun updateKit(kit: Kit, purchase: PurchaseExpense?): Boolean =
        database.withTransaction {
            val current = kits.findById(kit.id) ?: return@withTransaction false
            if (current.status != kit.status) return@withTransaction false

            kits.update(
                current.copy(
                    name = kit.name,
                    grade = kit.grade,
                    series = kit.series,
                    scale = kit.scale,
                    targetPrice = kit.targetPrice,
                    notes = kit.notes,
                    updatedAt = maxOf(current.updatedAt, kit.updatedAt),
                ),
            )
            if (current.status != KitStatus.WISHLIST) {
                val recorded = expenses.findKitPurchase(kit.id)
                when {
                    recorded == null && purchase != null -> expenses.insert(purchase.toEntity(kit.id))
                    recorded != null && purchase == null -> expenses.delete(recorded)
                    recorded != null && purchase != null -> expenses.update(
                        recorded.copy(
                            amount = purchase.amount,
                            date = purchase.date,
                            updatedAt = maxOf(recorded.updatedAt, purchase.recordedAt),
                        ),
                    )
                }
            }
            true
        }

    override suspend fun removeKit(id: UUID): Boolean = kits.deleteById(id) > 0

    override suspend fun purchaseWishlistKit(
        id: UUID,
        updatedAt: Long,
        purchase: PurchaseExpense?,
    ): WishlistPurchaseResult = database.withTransaction {
        val kit = kits.findById(id) ?: return@withTransaction WishlistPurchaseResult.NOT_FOUND
        if (kit.status != KitStatus.WISHLIST) {
            return@withTransaction WishlistPurchaseResult.NOT_ON_WISHLIST
        }

        kits.update(
            kit.copy(
                status = KitStatus.BACKLOG,
                targetPrice = null,
                updatedAt = updatedAt.coerceAtLeast(kit.updatedAt),
            ),
        )
        if (purchase != null) expenses.insert(purchase.toEntity(kit.id))
        WishlistPurchaseResult.MOVED
    }
}

internal fun KitEntity.toDomain() = Kit(
    id = id,
    name = name,
    grade = grade,
    series = series,
    scale = scale,
    status = status,
    targetPrice = targetPrice,
    rating = rating,
    notes = notes,
    startedAt = startedAt,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    coverPhotoId = coverPhotoId,
)

private fun Kit.toEntity() = KitEntity(
    id = id,
    name = name,
    grade = grade,
    series = series,
    scale = scale,
    status = status,
    targetPrice = targetPrice,
    rating = rating,
    notes = notes,
    startedAt = startedAt,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    coverPhotoId = coverPhotoId,
)

private fun PurchaseExpense.toEntity(kitId: UUID) = ExpenseEntity(
    id = id,
    kitId = kitId,
    category = ExpenseCategory.KIT,
    amount = amount,
    date = date,
    shop = shop,
    createdAt = recordedAt,
    updatedAt = recordedAt,
)
