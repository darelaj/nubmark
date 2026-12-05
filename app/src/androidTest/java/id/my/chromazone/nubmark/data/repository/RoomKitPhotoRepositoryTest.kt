package id.my.chromazone.nubmark.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.model.KIT_PHOTO_DIRECTORY
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.PhotoSource
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.Dispatchers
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
class RoomKitPhotoRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "photo-test-${UUID.randomUUID()}")
    private val database = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build()
    private val collection = CollectionUseCases(
        RoomCollectionRepository(database), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
    )
    private val journal = RoomBuildLogRepository(database)
    private val photos = RoomKitPhotoRepository(database, PrivatePhotoStore(directory, Dispatchers.IO))
    private val kit = KitInput("Test kit", KitGrade.HG, KitStatus.BACKLOG)

    @After
    fun clean() {
        database.close()
        directory.deleteRecursively()
    }

    @Test
    fun importsRotatedPrivateImagesAndThumbnailsWithoutSourceLocation() = runBlocking {
        val id = collection.createKit(kit)
        val fixture = fixture()
        assertTrue(photos.importPhoto(id, KitPhotoType.BOX, null, PhotoSource { fixture.inputStream() }, 10))
        val photo = photos.observe(id).first().single()
        val full = File(directory, photo.relativePath)
        val thumbnail = File(directory, photo.thumbnailPath)

        assertEquals(1600, dimensions(full).second)
        assertTrue(dimensions(full).first < dimensions(full).second)
        assertEquals(400, dimensions(thumbnail).second)
        val exif = ExifInterface(full)
        assertNull(exif.latLong)
        assertEquals(0, exif.rotationDegrees)
        assertEquals(photo.id, collection.findKit(id)?.coverPhotoId)
    }

    @Test
    fun coverAndAttachmentChangesStayWithTheirKitAndOrphansAreRecoverable() = runBlocking {
        val id = collection.createKit(kit)
        val other = collection.createKit(kit.copy(name = "Other kit"))
        val fixture = fixture()
        val source = PhotoSource { fixture.inputStream() }
        assertTrue(journal.save(id, null, LocalDate.of(2026, 1, 2), null, "Journal entry", 8))
        val entryId = journal.observe(id).first().single().id
        assertFalse(photos.importPhoto(other, KitPhotoType.WIP, entryId, source, 9))
        assertTrue(photos.importPhoto(id, KitPhotoType.WIP, entryId, source, 10))
        assertTrue(photos.importPhoto(id, KitPhotoType.FINAL, null, source, 20))
        val (second, first) = photos.observe(id).first()
        assertEquals(entryId, first.entryId)
        assertEquals(first.id, collection.findKit(id)?.coverPhotoId)
        assertFalse(photos.setCover(other, second.id, 30))
        assertTrue(photos.setCover(id, second.id, 30))

        assertTrue(journal.remove(id, entryId, 40))
        assertNull(photos.observe(id).first().last().entryId)
        assertTrue(File(directory, first.relativePath).isFile)
        assertTrue(photos.remove(id, second.id, 50))
        assertFalse(File(directory, second.relativePath).exists())
        assertEquals(first.id, collection.findKit(id)?.coverPhotoId)

        val abandoned = File(directory, "$KIT_PHOTO_DIRECTORY/.import-${UUID.randomUUID()}")
        assertTrue(abandoned.mkdirs())
        assertTrue(collection.removeKit(id))
        photos.cleanOrphans()
        assertFalse(abandoned.exists())
        assertFalse(File(directory, first.relativePath).exists())
    }

    @Test
    fun invalidImageLeavesNoRecordOrStagingFiles() = runBlocking {
        val id = collection.createKit(kit)
        val badImage = PhotoSource { ByteArrayInputStream("not an image".toByteArray()) }
        assertTrue(runCatching { photos.importPhoto(id, KitPhotoType.WIP, null, badImage, 10) }.isFailure)
        assertTrue(photos.observe(id).first().isEmpty())
        assertEquals(0, File(directory, KIT_PHOTO_DIRECTORY).listFiles().orEmpty().size)
    }

    private fun fixture(): File {
        val file = File(directory, "source.jpg")
        check(directory.mkdirs() || directory.isDirectory)
        val bitmap = Bitmap.createBitmap(1800, 600, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.BLUE)
            file.outputStream().use { output -> check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, output)) }
        } finally {
            bitmap.recycle()
        }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setLatLong(-6.2, 106.8)
            saveAttributes()
        }
        return file
    }

    private fun dimensions(file: File): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth to bounds.outHeight
    }
}
