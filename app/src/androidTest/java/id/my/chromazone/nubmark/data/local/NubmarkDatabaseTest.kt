package id.my.chromazone.nubmark.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NubmarkDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val kit = KitEntity(
        id = UUID.randomUUID(),
        name = "Test kit",
        grade = KitGrade.HG,
        status = KitStatus.BACKLOG,
        createdAt = 100L,
        updatedAt = 100L,
    )

    @Test
    fun kitAndExpenseSurviveReopenWithFullRupiahPrecision() = runBlocking {
        val databaseName = "nubmark-test-${UUID.randomUUID()}.db"
        val purchase = expense(kit.id, 3_000_000_001L)
        val paint = expense(null, 42_000L, ExpenseCategory.PAINT)
        try {
            Room.databaseBuilder(context, NubmarkDatabase::class.java, databaseName).build().useDatabase {
                it.kits().insert(kit)
                it.expenses().insert(purchase)
                it.expenses().insert(paint)
            }
            Room.databaseBuilder(context, NubmarkDatabase::class.java, databaseName).build().useDatabase {
                assertEquals(kit, it.kits().findById(kit.id))
                assertEquals(listOf(kit), it.kits().observeAll().first())
                assertEquals(purchase, it.expenses().findById(purchase.id))
                assertEquals(3_000_000_001L, it.expenses().observeKitSpend(kit.id).first())
                assertEquals(3_000_042_001L, it.expenses().observeTotalSpend().first())
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun removingKitRetainsItsExpenseInTheOverallLedger() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build().useDatabase {
            val purchase = expense(kit.id, 450_000L)
            it.kits().insert(kit)
            it.expenses().insert(purchase)
            it.kits().delete(kit)

            assertNull(it.kits().findById(kit.id))
            assertEquals(purchase.copy(kitId = null), it.expenses().findById(purchase.id))
            assertEquals(0L, it.expenses().observeKitSpend(kit.id).first())
            assertEquals(450_000L, it.expenses().observeTotalSpend().first())
        }
    }

    private suspend fun NubmarkDatabase.useDatabase(block: suspend (NubmarkDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    private fun expense(kitId: UUID?, amount: Long, category: ExpenseCategory = ExpenseCategory.KIT) =
        ExpenseEntity(
            id = UUID.randomUUID(),
            kitId = kitId,
            category = category,
            amount = amount,
            date = 200L,
            createdAt = 200L,
            updatedAt = 200L,
        )
}
