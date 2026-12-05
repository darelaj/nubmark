package id.my.chromazone.nubmark.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.PurchaseExpense
import id.my.chromazone.nubmark.domain.repository.WishlistPurchaseResult
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import id.my.chromazone.nubmark.domain.usecase.PurchaseDetails
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCollectionRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        NubmarkDatabase::class.java,
    ).build()
    private val repository = RoomCollectionRepository(database)
    private val now = Instant.parse("2026-01-02T03:04:05Z")
    private val collection = CollectionUseCases(repository, Clock.fixed(now, ZoneOffset.UTC))
    private val wanted = KitInput("  Test kit  ", KitGrade.HG, KitStatus.WISHLIST, targetPrice = 550_000L)

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun creationSeparatesWishlistAndRecordsOnlyActualSpend() = runBlocking {
        val wishlistId = collection.createKit(wanted)
        val ownedId = collection.createKit(
            KitInput("Already owned", KitGrade.MG, KitStatus.BACKLOG, purchase = PurchaseDetails(400_000L)),
        )

        val snapshot = collection.observeCollection().first()
        assertEquals(listOf(wishlistId), snapshot.wishlist.map { it.id })
        assertEquals(listOf(ownedId), snapshot.owned.map { it.id })
        assertEquals("Test kit", snapshot.wishlist.single().name)
        assertEquals(now.toEpochMilli(), snapshot.wishlist.single().createdAt)
        assertEquals(0L, collection.observeKitSpend(wishlistId).first())
        assertEquals(400_000L, collection.observeKitSpend(ownedId).first())
        assertEquals(400_000L, collection.observeTotalSpend().first())
    }

    @Test
    fun ownedKitObservationFollowsTheSameRecordThroughPurchaseEditAndRemoval() = runBlocking {
        val id = collection.createKit(wanted)
        val names = Channel<String?>()
        val observer = launch { collection.observeOwnedKit(id).collect { names.send(it?.name) } }
        try {
            withTimeout(5_000) {
                assertNull(names.receive())
                collection.purchaseWishlistKit(id)
                assertEquals("Test kit", names.receive())
                collection.editKit(id, wanted.copy(name = "Renamed kit", status = KitStatus.BACKLOG, targetPrice = null))
                assertEquals("Renamed kit", names.receive())
                collection.removeKit(id)
                assertNull(names.receive())
            }
        } finally {
            observer.cancel()
        }
    }

    @Test
    fun concurrentPurchasesMoveKitAndChargeExactlyOnce() = runBlocking {
        val id = collection.createKit(wanted)
        val results = List(2) {
            async { collection.purchaseWishlistKit(id, PurchaseDetails(500_000L)) }
        }.awaitAll()

        assertEquals(1, results.count { it == WishlistPurchaseResult.MOVED })
        assertEquals(1, results.count { it == WishlistPurchaseResult.NOT_ON_WISHLIST })
        val moved = collection.observeCollection().first().owned.single()
        assertEquals(id, moved.id)
        assertEquals(KitStatus.BACKLOG, moved.status)
        assertNull(moved.targetPrice)
        assertEquals(500_000L, collection.observeTotalSpend().first())
    }

    @Test
    fun zeroOrOmittedCostRemainDistinct() = runBlocking {
        val unknown = collection.createKit(wanted)
        assertEquals(WishlistPurchaseResult.MOVED, collection.purchaseWishlistKit(unknown))
        assertEquals(0, expenseCount())

        val zero = collection.createKit(wanted)
        assertEquals(WishlistPurchaseResult.MOVED, collection.purchaseWishlistKit(zero, PurchaseDetails(0L)))
        assertEquals(1, expenseCount())
        assertEquals(0L, collection.observeTotalSpend().first())
    }

    @Test
    fun failedExpenseInsertRollsBackStatusTransition() = runBlocking {
        val kitId = collection.createKit(wanted)
        val expenseId = UUID.randomUUID()
        val timestamp = now.toEpochMilli()
        database.expenses().insert(
            ExpenseEntity(
                id = expenseId,
                kitId = null,
                category = ExpenseCategory.PAINT,
                amount = 25_000L,
                date = timestamp,
                createdAt = timestamp,
                updatedAt = timestamp,
            ),
        )

        val attemptedPurchase = PurchaseExpense(expenseId, 500_000L, timestamp, null, timestamp)
        val failure = runCatching { repository.purchaseWishlistKit(kitId, timestamp, attemptedPurchase) }

        assertTrue(failure.isFailure)
        assertEquals(KitStatus.WISHLIST, collection.findKit(kitId)?.status)
        assertEquals(550_000L, collection.findKit(kitId)?.targetPrice)
        assertEquals(25_000L, collection.observeTotalSpend().first())
    }

    @Test
    fun invalidCreationOrNegativePurchaseMakesNoWrites() = runBlocking {
        val invalidKits = listOf(
            wanted.copy(name = " "),
            wanted.copy(status = KitStatus.BUILDING),
            wanted.copy(purchase = PurchaseDetails(10L)),
            wanted.copy(targetPrice = -1L),
        )
        for (input in invalidKits) {
            val error = runCatching { collection.createKit(input) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        }
        assertTrue(collection.observeCollection().first().wishlist.isEmpty())
        assertTrue(collection.observeCollection().first().owned.isEmpty())

        val id = collection.createKit(wanted)
        val error = runCatching { collection.purchaseWishlistKit(id, PurchaseDetails(-1L)) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals(KitStatus.WISHLIST, collection.findKit(id)?.status)
        assertEquals(0L, collection.observeTotalSpend().first())
    }

    @Test
    fun editChangesTheSamePurchaseAndKeepsOtherExpenses() = runBlocking {
        val boughtAt = now.minusSeconds(86_400)
        val input = KitInput(
            "Original name", KitGrade.HG, KitStatus.BACKLOG,
            purchase = PurchaseDetails(400_000L, shop = "Kit shop", purchasedAt = boughtAt),
        )
        val kitId = collection.createKit(input)
        val original = checkNotNull(collection.findKitForEdit(kitId)?.purchase)
        database.expenses().insert(
            ExpenseEntity(
                id = UUID.randomUUID(),
                kitId = kitId,
                category = ExpenseCategory.PAINT,
                amount = 25_000L,
                date = now.toEpochMilli(),
                createdAt = now.toEpochMilli(),
                updatedAt = now.toEpochMilli(),
            ),
        )

        val edited = input.copy(name = " Updated name ", purchase = PurchaseDetails(500_000L))
        assertTrue(collection.editKit(kitId, edited))
        assertTrue(collection.editKit(kitId, edited))
        assertEquals("Updated name", collection.findKit(kitId)?.name)
        assertEquals(original.copy(amount = 500_000L), collection.findKitForEdit(kitId)?.purchase)
        assertEquals(2, expenseCount())
        assertEquals(525_000L, collection.observeKitSpend(kitId).first())

        assertTrue(collection.editKit(kitId, edited.copy(purchase = null)))
        assertNull(collection.findKitForEdit(kitId)?.purchase)
        assertEquals(25_000L, collection.observeTotalSpend().first())
        assertEquals(1, expenseCount())
    }

    @Test
    fun wishlistEditsCannotOverwriteAnAlreadyPurchasedKit() = runBlocking {
        val id = collection.createKit(wanted)
        assertTrue(collection.editKit(id, wanted.copy(targetPrice = 600_000L)))
        assertEquals(600_000L, collection.findKit(id)?.targetPrice)
        assertEquals(WishlistPurchaseResult.MOVED, collection.purchaseWishlistKit(id, PurchaseDetails(500_000L)))

        assertFalse(collection.editKit(id, wanted.copy(name = "Stale", targetPrice = 100_000L)))
        assertEquals("Test kit", collection.findKit(id)?.name)
        assertEquals(KitStatus.BACKLOG, collection.findKit(id)?.status)
        assertEquals(500_000L, collection.observeTotalSpend().first())
    }

    @Test
    fun removingKitRetainsItsPurchaseAsGeneralSpend() = runBlocking {
        val id = collection.createKit(
            KitInput("Owned kit", KitGrade.HG, KitStatus.BACKLOG, purchase = PurchaseDetails(140_000L)),
        )
        val purchaseId = checkNotNull(collection.findKitForEdit(id)?.purchase).id

        assertTrue(collection.removeKit(id))
        assertFalse(collection.removeKit(id))
        assertNull(collection.findKit(id))
        val retained = checkNotNull(database.expenses().findById(purchaseId))
        assertNull(retained.kitId)
        assertEquals(140_000L, collection.observeTotalSpend().first())
    }

    private fun expenseCount(): Int = database.openHelper.readableDatabase
        .query("SELECT COUNT(*) FROM expenses")
        .use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }
}
