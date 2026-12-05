package id.my.chromazone.nubmark.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.ExpenseInput
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.ExpenseUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import id.my.chromazone.nubmark.domain.usecase.PurchaseDetails
import java.math.BigInteger
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomExpenseRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, NubmarkDatabase::class.java,
    ).build()
    private val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    private val collection = CollectionUseCases(RoomCollectionRepository(database), clock)
    private val expenses = ExpenseUseCases(RoomExpenseRepository(database), clock)
    private val paint = ExpenseInput(ExpenseCategory.PAINT, 42_000L, 1, shop = " Hobby shop ", note = " Primer ")

    @After
    fun close() = database.close()

    @Test
    fun scopedAndOverallTotalsIncludeEachPurchaseOnceAndKeepDeletedKitHistory() = runBlocking {
        val owned = KitInput("Owned kit", KitGrade.HG, KitStatus.BACKLOG, purchase = PurchaseDetails(100_000))
        val kit = collection.createKit(owned)
        val wishlist = collection.createKit(KitInput("Wishlist kit", KitGrade.HG, KitStatus.WISHLIST))
        assertFalse(expenses.save(wishlist, null, paint))
        assertTrue(expenses.save(kit, null, paint))
        assertTrue(expenses.save(null, null, ExpenseInput(ExpenseCategory.TOOL, 15_000, 2)))

        val scoped = expenses.observe(kit).first()
        assertEquals(BigInteger.valueOf(142_000), scoped.total)
        assertEquals(listOf(ExpenseCategory.PAINT, ExpenseCategory.KIT), scoped.entries.map { it.category })
        assertEquals("Hobby shop", scoped.entries.first().shop)
        assertEquals("Primer", scoped.entries.first().note)
        assertEquals(BigInteger.valueOf(157_000), expenses.observe(null).first().total)

        val purchase = scoped.entries.single { it.category == ExpenseCategory.KIT }
        assertFalse(expenses.save(kit, null, paint.copy(category = ExpenseCategory.KIT)))
        assertFalse(expenses.save(kit, purchase.id, paint))
        assertFalse(expenses.remove(null, purchase.id))
        assertTrue(collection.editKit(kit, owned.copy(purchase = PurchaseDetails(115_000))))

        val updated = expenses.observe(kit).first()
        assertEquals(BigInteger.valueOf(157_000), updated.total)
        assertEquals(purchase.id, updated.entries.single { it.category == ExpenseCategory.KIT }.id)
        assertTrue(collection.removeKit(kit))
        assertTrue(expenses.observe(kit).first().entries.isEmpty())
        val detached = expenses.observe(null).first()
        assertEquals(BigInteger.valueOf(172_000), detached.total)
        detached.entries.forEach { assertNull(it.kitId) }
        assertTrue(expenses.remove(null, purchase.id))
        assertEquals(BigInteger.valueOf(57_000), expenses.observe(null).first().total)
    }

    @Test
    fun manualEditsPreserveOwnershipAndHighRupiahTotalsRemainExact() = runBlocking {
        val kit = collection.createKit(KitInput("Small kit", KitGrade.HG, KitStatus.BACKLOG))
        val other = collection.createKit(KitInput("Other kit", KitGrade.EG, KitStatus.BACKLOG))
        assertFalse(expenses.save(kit, null, paint.copy(amount = -200)))
        assertTrue(expenses.save(kit, null, paint))
        val original = expenses.observe(kit).first().entries.single()
        assertFalse(expenses.save(other, original.id, paint.copy(amount = 25_000)))
        assertFalse(expenses.remove(other, original.id))
        assertTrue(expenses.save(null, original.id, paint.copy(amount = Long.MAX_VALUE)))
        val edited = expenses.observe(kit).first().entries.single()
        assertEquals(kit, edited.kitId)
        assertEquals(original.id, edited.id)
        assertTrue(expenses.save(null, null, paint.copy(amount = 1)))
        val expected = BigInteger.valueOf(Long.MAX_VALUE) + BigInteger.ONE
        assertEquals(expected, expenses.observe(null).first().total)
    }
}
