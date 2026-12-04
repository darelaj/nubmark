package id.my.chromazone.nubmark.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.BuildLogUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomBuildLogRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, NubmarkDatabase::class.java,
    ).build()
    private val collection = CollectionUseCases(
        RoomCollectionRepository(database), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
    )
    private val now = Instant.parse("2026-01-20T01:02:03Z")
    private val journal = BuildLogUseCases(RoomBuildLogRepository(database), Clock.fixed(now, ZoneOffset.UTC))
    private val kit = KitInput("Test kit", KitGrade.HG, KitStatus.BACKLOG)
    private val firstDate = LocalDate.of(2026, 1, 2)
    private val secondDate = firstDate.plusDays(1)

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun journalSavesDatedEntriesAndEditsTheSameRecord() = runBlocking {
        val kitId = collection.createKit(kit)
        assertTrue(journal.save(kitId, null, secondDate, "  Paint  ", "  Applied primer. "))
        assertTrue(journal.save(kitId, null, firstDate, "", "Opened the box."))
        val original = journal.observe(kitId).first()
        assertEquals(listOf(secondDate, firstDate), original.map { it.date })
        assertEquals(listOf("Applied primer.", "Opened the box."), original.map { it.body })
        assertEquals(listOf("Paint", null), original.map { it.title })
        assertEquals(now.toEpochMilli(), collection.findKit(kitId)?.updatedAt)

        val earlier = firstDate.minusDays(1)
        assertTrue(journal.save(kitId, original.first().id, earlier, "Paint", "Prepared primer."))
        val updated = journal.observe(kitId).first()
        assertEquals(listOf(firstDate, earlier), updated.map { it.date })
        assertEquals(original.first().id, updated.last().id)
        assertEquals("Prepared primer.", updated.last().body)
    }

    @Test
    fun journalRejectsInvalidOrNonOwnedWritesAndCascadesKitRemoval() = runBlocking {
        val kitId = collection.createKit(kit)
        val another = collection.createKit(kit.copy(name = "Another kit"))
        val wish = collection.createKit(kit.copy(name = "Wishlist kit", status = KitStatus.WISHLIST))
        assertFalse(journal.save(kitId, null, firstDate, "Title", "   "))
        assertFalse(journal.save(wish, null, firstDate, "Title", "Wishlist data"))
        assertFalse(journal.save(UUID.randomUUID(), null, firstDate, "Title", "Missing kit"))
        assertTrue(journal.save(kitId, null, firstDate, "", "Only the owner can change this."))
        val entry = journal.observe(kitId).first().single()
        assertFalse(journal.save(another, entry.id, firstDate, "", "Other kit change"))
        assertFalse(journal.remove(another, entry.id))
        assertEquals(listOf(entry), journal.observe(kitId).first())

        assertTrue(journal.remove(kitId, entry.id))
        assertTrue(journal.observe(kitId).first().isEmpty())
        assertTrue(journal.save(kitId, null, secondDate, "", "Second entry"))
        assertTrue(collection.removeKit(kitId))
        assertTrue(journal.observe(kitId).first().isEmpty())
    }
}
