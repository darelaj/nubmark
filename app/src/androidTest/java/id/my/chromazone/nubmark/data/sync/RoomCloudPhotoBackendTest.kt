package id.my.chromazone.nubmark.data.sync

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.local.cloudOutboxCallback
import id.my.chromazone.nubmark.data.remote.CloudAction
import id.my.chromazone.nubmark.data.remote.CloudCover
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudOperation
import id.my.chromazone.nubmark.data.remote.CloudPushBatch
import id.my.chromazone.nubmark.data.remote.Credentials
import id.my.chromazone.nubmark.data.remote.createCloudApi
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCloudPhotoBackendTest {
    @Test
    fun downloadsTheExactPhotoAndThumbnailBeforeLinkingTheCoverAndJournal() = runBlocking {
        val endpoint = InstrumentationRegistry.getArguments().getString("nubmarkBackendUrl")
        assumeTrue("Requires the disposable Nubmark loopback backend", !endpoint.isNullOrBlank())
        val url = requireNotNull(endpoint).toHttpUrl()
        require(url.scheme == "http" && url.host == "127.0.0.1")
        val api = createCloudApi(url)
        val reader = createCloudApi(url)
        val credentials = Credentials("fixture-${UUID.randomUUID()}@example.com", "synthetic photo fixture password")
        val account = requireNotNull(api.register(credentials).body())
        val authorization = "Bearer ${requireNotNull(api.login(credentials).body()).accessToken}"
        val readAuthorization = "Bearer ${requireNotNull(reader.login(credentials).body()).accessToken}"
        val kit = UUID.randomUUID()
        val journal = UUID.randomUUID()
        val photo = UUID.randomUUID()
        val build = CloudOperation(
            UUID.randomUUID().toString(), CloudEntity.KIT, kit.toString(), CloudAction.CREATE,
            values = buildJsonObject {
                put("name", "Synthetic photo fixture")
                put("grade", "HG")
                put("status", "BACKLOG")
            },
        )
        val entry = CloudOperation(
            UUID.randomUUID().toString(), CloudEntity.JOURNAL, journal.toString(), CloudAction.CREATE,
            parentKitId = kit.toString(),
            values = buildJsonObject {
                put("loggedAt", "2026-12-06T00:00:00Z")
                put("body", "A fixture for the attached photo.")
            },
        )
        assertTrue(api.push(authorization, CloudPushBatch(listOf(build, entry))).isSuccessful)
        val bitmap = Bitmap.createBitmap(48, 24, Bitmap.Config.ARGB_8888)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        bitmap.recycle()
        val uploaded = api.uploadPhoto(
            authorization, kit.toString(), photo.toString().toRequestBody(), "WIP".toRequestBody(),
            journal.toString().toRequestBody(),
            MultipartBody.Part.createFormData("image", "fixture.jpg", jpeg.toRequestBody("image/jpeg".toMediaType())),
        )
        assertEquals(201, uploaded.code())
        assertTrue(api.updateCover(authorization, kit.toString(), "\"1\"", CloudCover(photo.toString())).isSuccessful)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = File(context.cacheDir, "photo-test-${UUID.randomUUID()}")
        assertTrue(isolated.mkdirs())
        val db = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java)
            .addCallback(cloudOutboxCallback)
            .build()
        try {
            val outbox = RoomCloudOutbox(db)
            outbox.beginCapture(account.id)
            val records = CloudSyncCycle(reader, RoomCloudSyncStore(db))
            val media = RoomCloudPhotoPull(
                db, PrivatePhotoStore(isolated, Dispatchers.IO), PhotoFileLock(),
                CloudPhotoDownloader(reader, isolated, Dispatchers.IO),
            )
            assertEquals(SyncCycleOutcome.COMPLETE, records.run(account.id, readAuthorization) { true })
            assertNull(db.kits().findById(kit)?.coverPhotoId)
            assertNull(db.kitPhotos().findById(photo))
            assertEquals(SyncCycleOutcome.COMPLETE, media.run(account.id, readAuthorization) { true })
            assertEquals(journal, db.kitPhotos().findById(photo)?.entryId)
            assertEquals(photo, db.kits().findById(kit)?.coverPhotoId)
            assertTrue(outbox.pending(account.id).isEmpty())
            for (thumbnail in listOf(false, true)) {
                val reply = reader.downloadPhoto(readAuthorization, kit.toString(), photo.toString(), if (thumbnail) "thumbnail" else null)
                val expected = requireNotNull(reply.body()).bytes()
                assertArrayEquals(expected, File(isolated, kitPhotoPath(photo, thumbnail)).readBytes())
            }

            assertEquals(204, api.deletePhoto(authorization, kit.toString(), photo.toString(), "\"1\"").code())
            assertEquals(SyncCycleOutcome.COMPLETE, records.run(account.id, readAuthorization) { true })
            assertEquals(SyncCycleOutcome.COMPLETE, media.run(account.id, readAuthorization) { true })
            assertNull(db.kitPhotos().findById(photo))
            assertNull(db.kits().findById(kit)?.coverPhotoId)
            assertFalse(File(isolated, kitPhotoPath(photo, false)).exists())
            assertFalse(File(isolated, kitPhotoPath(photo, true)).exists())
        } finally {
            db.close()
            isolated.deleteRecursively()
        }
        Unit
    }
}
