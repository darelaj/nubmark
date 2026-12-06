package id.my.chromazone.nubmark.data.local

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCloudOutboxTest {
    @Test
    fun capturesOnlyTheSelectedAccountAndKeepsNewEditsAfterAnOldAcknowledgment() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java)
            .addCallback(cloudOutboxCallback)
            .build()
        try {
            val outbox = RoomCloudOutbox(db)
            val id = UUID.fromString("00000000-0000-0000-0000-000000000006")
            val original = KitEntity(
                id = id, name = "Studio kit", grade = KitGrade.HG, status = KitStatus.BACKLOG,
                createdAt = 1L, updatedAt = 1L,
            )
            db.kits().insert(original)
            assertTrue(outbox.pending("fixture-a").isEmpty())
            outbox.beginCapture("fixture-a")
            val queued = outbox.pending("fixture-a").single()
            assertEquals(id.toString(), queued.recordId)
            assertFalse(queued.deleted)
            db.kits().update(original.copy(name = "Edited kit"))
            assertFalse(outbox.acknowledge(queued))
            val edited = outbox.pending("fixture-a").single()
            assertTrue(edited.generation > queued.generation)

            outbox.applyWithoutCapture { db.kits().update(original.copy(name = "Remote edit")) }
            assertEquals(edited.generation, outbox.pending("fixture-a").single().generation)
            val failure = runCatching {
                db.withTransaction {
                    db.kits().update(original.copy(name = "Rollback"))
                    error("Discard the fixture transaction")
                }
            }
            assertTrue(failure.isFailure)
            assertEquals("Remote edit", db.kits().findById(id)?.name)
            assertEquals(edited.generation, outbox.pending("fixture-a").single().generation)
            assertTrue(outbox.pending("fixture-b").isEmpty())
            db.kits().deleteById(id)
            val deleted = outbox.pending("fixture-a").single()
            assertTrue(deleted.deleted)
            assertTrue(outbox.acknowledge(deleted))
            outbox.pauseCapture("fixture-a")
            db.kits().insert(original)
            assertTrue(outbox.pending("fixture-a").isEmpty())
            outbox.beginCapture("fixture-b")
            assertEquals(id.toString(), outbox.pending("fixture-b").single().recordId)
        } finally {
            db.close()
        }
    }
}
