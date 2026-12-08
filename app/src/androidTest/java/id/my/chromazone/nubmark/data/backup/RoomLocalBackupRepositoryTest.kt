package id.my.chromazone.nubmark.data.backup

import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.BuildLogEntity
import id.my.chromazone.nubmark.data.local.BuildSessionEntity
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import id.my.chromazone.nubmark.domain.repository.BackupException
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomLocalBackupRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "backup-test-${UUID.randomUUID()}").apply { mkdirs() }
    private val databases = mutableListOf<NubmarkDatabase>()
    private val clock = Clock.fixed(Instant.ofEpochMilli(2_000_000), ZoneOffset.UTC)

    @After
    fun clean() {
        databases.forEach { it.close() }
        root.deleteRecursively()
    }

    @Test
    fun roundTripRestoresTheExactCoverJournalSessionAndExpense() = runBlocking {
        val source = sandbox("source")
        val destination = sandbox("destination")
        val fixture = source.seed("Recorded kit")
        destination.seed("To be replaced")

        val bytes = source.export()
        val preview = destination.repository.prepare { ByteArrayInputStream(bytes) }
        assertEquals(listOf(1, 1, 1, 1), listOf(preview.kits, preview.photos, preview.journalEntries, preview.completedSessions))
        assertEquals("To be replaced", destination.database.backup().kits().single().name)
        destination.repository.replace(preview.id)

        val actual = destination.database.backup()
        assertEquals(fixture.kit, actual.kits().single())
        assertEquals(fixture.log, actual.journal().single())
        assertEquals(fixture.session, actual.sessions().single())
        assertEquals(fixture.photo, actual.photos().single())
        assertEquals(fixture.expense, actual.expenses().single())
        assertEquals(fixture.photo.id, actual.kits().single().coverPhotoId)
        assertEquals(fixture.log.id, actual.photos().single().entryId)
        assertEquals(source.checksums(fixture.photo), destination.checksums(fixture.photo))
        assertFalse(File(destination.noBackup, "nubmark-restore.pending").exists())

        val repeat = destination.repository.prepare { ByteArrayInputStream(bytes) }
        destination.repository.replace(repeat.id)
        assertEquals(fixture.photo, actual.photos().single())
        assertEquals(source.checksums(fixture.photo), destination.checksums(fixture.photo))
    }

    @Test
    fun aDatabaseFailureRollsBackRowsAndNewlyInstalledPhotos() = runBlocking {
        val source = sandbox("source")
        val destination = sandbox("destination")
        val new = source.seed("Reject this restore")
        val old = destination.seed("Keep this kit")
        val before = destination.checksums(old.photo)
        destination.database.openHelper.writableDatabase.execSQL(
            """
                CREATE TRIGGER test_reject_restore BEFORE INSERT ON kits WHEN NEW.name = 'Reject this restore'
                BEGIN SELECT RAISE(ABORT, 'test failure'); END
            """.trimIndent(),
        )

        val bytes = source.export()
        val preview = destination.repository.prepare { ByteArrayInputStream(bytes) }
        assertTrue(runCatching { destination.repository.replace(preview.id) }.isFailure)
        assertEquals(listOf(old.kit), destination.database.backup().kits())
        assertEquals(before, destination.checksums(old.photo))
        assertFalse(File(destination.files, new.photo.relativePath).exists())
        assertFalse(File(destination.noBackup, "nubmark-restore.pending").exists())
    }

    @Test
    fun anImageIdentityConflictLeavesExistingDataIntact() = runBlocking {
        val source = sandbox("source")
        val destination = sandbox("destination")
        val fixture = source.seed("Original kit")
        val bytes = source.export()
        destination.database.kits().insert(fixture.kit)
        destination.database.kitPhotos().insert(fixture.photo.copy(entryId = null))
        writeJpeg(File(destination.files, fixture.photo.relativePath), 48, Color.RED)
        writeJpeg(File(destination.files, fixture.photo.thumbnailPath), 24, Color.RED)
        val original = destination.checksums(fixture.photo)
        val preview = destination.repository.prepare { ByteArrayInputStream(bytes) }
        val failure = runCatching { destination.repository.replace(preview.id) }.exceptionOrNull() as BackupException

        assertEquals(BackupFailure.MEDIA_CONFLICT, failure.failure)
        assertEquals(original, destination.checksums(fixture.photo))
        assertTrue(destination.database.backup().sessions().isEmpty())
        assertEquals(fixture.kit, destination.database.backup().kits().single())
    }

    private fun sandbox(name: String): Sandbox {
        val db = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build().also(databases::add)
        val files = File(root, "$name/files").apply { mkdirs() }
        val cache = File(root, "$name/cache").apply { mkdirs() }
        val noBackup = File(root, "$name/no-backup").apply { mkdirs() }
        return Sandbox(db, files, noBackup, RoomLocalBackupRepository(db, files, cache, noBackup, PhotoFileLock(), Dispatchers.IO, clock))
    }

    private class Sandbox(
        val database: NubmarkDatabase,
        val files: File,
        val noBackup: File,
        val repository: RoomLocalBackupRepository,
    ) {
        suspend fun export(): ByteArray {
            val output = ByteArrayOutputStream()
            repository.export { output }
            return output.toByteArray()
        }

        suspend fun seed(name: String): Fixture {
            val dao = database.backup()
            val kit = KitEntity(
                UUID.randomUUID(), name, KitGrade.HG, status = KitStatus.COMPLETED,
                startedAt = 500, completedAt = 5_000, createdAt = 100, updatedAt = 5_000, coverPhotoId = UUID.randomUUID(),
            )
            val log = BuildLogEntity(UUID.randomUUID(), kit.id, 0, "First work", "Assembled the model.", 100, 200)
            val session = BuildSessionEntity(
                UUID.randomUUID(), kit.id, 500, 5_000, 4_000, createdAt = 5_000, updatedAt = 5_000,
            )
            val expense = ExpenseEntity(
                UUID.randomUUID(), kit.id, ExpenseCategory.KIT, 150_000, 0, createdAt = 100, updatedAt = 100,
            )
            val photoId = checkNotNull(kit.coverPhotoId)
            val photo = KitPhotoEntity(
                photoId, kit.id, KitPhotoType.FINAL, log.id, kitPhotoPath(photoId, false), kitPhotoPath(photoId, true), 2_000, 2_500,
            )

            dao.insertKits(listOf(kit))
            dao.insertJournal(listOf(log))
            dao.insertSessions(listOf(session))
            dao.insertExpenses(listOf(expense))
            dao.insertPhotos(listOf(photo))
            writeJpeg(File(files, photo.relativePath), 48, Color.BLUE)
            writeJpeg(File(files, photo.thumbnailPath), 24, Color.BLUE)
            return Fixture(kit, log, session, photo, expense)
        }

        fun checksums(photo: KitPhotoEntity): List<String> =
            listOf(photo.relativePath, photo.thumbnailPath).map { path -> fileDigest(path, File(files, path)).sha256 }
    }

    private data class Fixture(
        val kit: KitEntity,
        val log: BuildLogEntity,
        val session: BuildSessionEntity,
        val photo: KitPhotoEntity,
        val expense: ExpenseEntity,
    )
}

private fun writeJpeg(file: File, edge: Int, color: Int) {
    file.parentFile?.mkdirs()
    val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
    try {
        bitmap.eraseColor(color)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
    } finally {
        bitmap.recycle()
    }
}
