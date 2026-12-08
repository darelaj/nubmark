package id.my.chromazone.nubmark.data.sync

import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.local.cloudOutboxCallback
import id.my.chromazone.nubmark.data.remote.CloudAction
import id.my.chromazone.nubmark.data.remote.CloudApi
import id.my.chromazone.nubmark.data.remote.CloudCover
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudOperation
import id.my.chromazone.nubmark.data.remote.CloudPhoto
import id.my.chromazone.nubmark.data.remote.CloudPushBatch
import id.my.chromazone.nubmark.data.remote.Credentials
import id.my.chromazone.nubmark.data.remote.createCloudApi
import id.my.chromazone.nubmark.data.repository.RoomKitPhotoRepository
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PhotoReplacementJournal
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.cloud.CloudPhotoQueue
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response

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
        val jpeg = syntheticJpeg()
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
                PhotoReplacementJournal(isolated, db, Dispatchers.IO),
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

    @Test
    fun replaysAPhotoUploadAndSettlesADeletionAfterLostReceipts() = runBlocking {
        val endpoint = InstrumentationRegistry.getArguments().getString("nubmarkBackendUrl")
        assumeTrue("Requires the disposable Nubmark loopback backend", !endpoint.isNullOrBlank())
        val url = requireNotNull(endpoint).toHttpUrl()
        require(url.scheme == "http" && url.host == "127.0.0.1")
        val api = createCloudApi(url)
        val credentials = Credentials("fixture-${UUID.randomUUID()}@example.com", "synthetic photo replay password")
        val account = requireNotNull(api.register(credentials).body())
        val authorization = "Bearer ${requireNotNull(api.login(credentials).body()).accessToken}"
        val otherSession = "Bearer ${requireNotNull(api.login(credentials).body()).accessToken}"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = File(context.cacheDir, "photo-replay-${UUID.randomUUID()}")
        assertTrue(isolated.mkdirs())
        val db = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java)
            .addCallback(cloudOutboxCallback)
            .build()
        val readerDb = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java)
            .addCallback(cloudOutboxCallback)
            .build()
        val readerRoot = File(isolated, "reader")
        try {
            assertTrue(readerRoot.mkdirs())
            val storage = PrivatePhotoStore(isolated, Dispatchers.IO)
            val lock = PhotoFileLock()
            val local = RoomKitPhotoRepository(db, storage, lock)
            val recordCycle = CloudSyncCycle(api, RoomCloudSyncStore(db))
            val push = RoomCloudPhotoPush(db, storage, lock, api, Dispatchers.IO)
            val outbox = RoomCloudOutbox(db)
            outbox.beginCapture(account.id)
            val kit = UUID.randomUUID()
            db.kits().insert(
                KitEntity(kit, "Photo replay fixture", KitGrade.HG, status = KitStatus.BACKLOG, createdAt = 1, updatedAt = 1),
            )
            val jpeg = syntheticJpeg()
            assertTrue(local.importPhoto(kit, KitPhotoType.WIP, null, { jpeg.inputStream() }, 20))
            val photo = db.kitPhotos().allIds().single()
            assertEquals(CloudPhotoQueue(1, 0), db.cloudSyncInbox().observePhotoQueue(account.id).first())
            assertEquals(SyncCycleOutcome.COMPLETE, recordCycle.run(account.id, authorization) { true })
            assertTrue(outbox.pending(account.id).any { it.entity == "kit" && it.recordId == kit.toString() })

            val withoutReceipt = RoomCloudPhotoPush(
                db, storage, lock, LoseInitialPhotoReceipt(api), Dispatchers.IO,
            )
            assertEquals(SyncCycleOutcome.RETRY, withoutReceipt.run(account.id, authorization, retryOnly = false) { true })
            assertTrue(db.cloudSyncProgress().lease(account.id, "kitPhoto", photo.toString()) != null)
            assertEquals(CloudPhotoQueue(1, 0), db.cloudSyncInbox().observePhotoQueue(account.id).first())
            assertEquals(SyncCycleOutcome.COMPLETE, push.run(account.id, authorization, retryOnly = true) { true })
            assertNull(db.cloudSyncProgress().lease(account.id, "kitPhoto", photo.toString()))
            assertEquals(CloudPhotoQueue(0, 0), db.cloudSyncInbox().observePhotoQueue(account.id).first())

            assertEquals(SyncCycleOutcome.COMPLETE, recordCycle.run(account.id, authorization) { true })
            val reader = createCloudApi(url)
            RoomCloudOutbox(readerDb).beginCapture(account.id)
            val readerCycle = CloudSyncCycle(reader, RoomCloudSyncStore(readerDb))
            val readerMedia = RoomCloudPhotoPull(
                readerDb, PrivatePhotoStore(readerRoot, Dispatchers.IO), PhotoFileLock(),
                CloudPhotoDownloader(reader, readerRoot, Dispatchers.IO),
                PhotoReplacementJournal(readerRoot, readerDb, Dispatchers.IO),
            )
            assertEquals(SyncCycleOutcome.COMPLETE, readerCycle.run(account.id, otherSession) { true })
            assertNull(readerDb.kits().findById(kit)?.coverPhotoId)
            assertEquals(CloudPhotoQueue(0, 1), readerDb.cloudSyncInbox().observePhotoQueue(account.id).first())
            assertEquals(SyncCycleOutcome.COMPLETE, readerMedia.run(account.id, otherSession) { true })
            assertEquals(photo, readerDb.kits().findById(kit)?.coverPhotoId)
            assertEquals(CloudPhotoQueue(0, 0), readerDb.cloudSyncInbox().observePhotoQueue(account.id).first())
            val downloaded = File(readerRoot, kitPhotoPath(photo, false))
            assertTrue(downloaded.isFile)
            assertEquals(SyncCycleOutcome.COMPLETE, readerCycle.run(account.id, otherSession) { false })
            assertTrue(downloaded.isFile)
            assertTrue(local.remove(kit, photo, 30))
            assertEquals(CloudPhotoQueue(1, 0), db.cloudSyncInbox().observePhotoQueue(account.id).first())
            assertEquals(SyncCycleOutcome.COMPLETE, recordCycle.run(account.id, authorization) { true })
            val withoutDeleteReceipt = RoomCloudPhotoPush(
                db, storage, lock, LosePhotoDeleteReceipt(api), Dispatchers.IO,
            )
            assertEquals(SyncCycleOutcome.RETRY, withoutDeleteReceipt.run(account.id, authorization, retryOnly = false) { true })
            assertEquals(CloudPhotoQueue(1, 0), db.cloudSyncInbox().observePhotoQueue(account.id).first())
            assertEquals(SyncCycleOutcome.COMPLETE, push.run(account.id, authorization, retryOnly = true) { true })
            assertEquals(SyncCycleOutcome.COMPLETE, recordCycle.run(account.id, authorization) { true })
            assertEquals(CloudPhotoQueue(0, 0), db.cloudSyncInbox().observePhotoQueue(account.id).first())
            assertNull(db.cloudSyncProgress().lease(account.id, "kitPhoto", photo.toString()))
            assertTrue(db.cloudSyncProgress().remoteRevision(account.id, "kitPhoto", photo.toString())?.deleted == true)
            assertEquals(SyncCycleOutcome.COMPLETE, readerCycle.run(account.id, otherSession) { true })
            assertEquals(SyncCycleOutcome.COMPLETE, readerMedia.run(account.id, otherSession) { true })
            assertNull(readerDb.kitPhotos().findById(photo))
            assertNull(readerDb.kits().findById(kit)?.coverPhotoId)
            assertFalse(downloaded.exists())
        } finally {
            readerDb.close()
            db.close()
            isolated.deleteRecursively()
        }
        Unit
    }

    @Test
    fun sameIdPhotoSupportsBothChoicesAndRecoversAnInterruptedReplacement() = runBlocking {
        val endpoint = InstrumentationRegistry.getArguments().getString("nubmarkBackendUrl")
        assumeTrue("Requires the disposable Nubmark loopback backend", !endpoint.isNullOrBlank())
        val url = requireNotNull(endpoint).toHttpUrl()
        require(url.scheme == "http" && url.host == "127.0.0.1")
        val api = createCloudApi(url)
        val credentials = Credentials("collision-${UUID.randomUUID()}@example.com", "synthetic photo conflict password")
        val account = requireNotNull(api.register(credentials).body())
        val authorization = "Bearer ${requireNotNull(api.login(credentials).body()).accessToken}"
        val kit = UUID.randomUUID()
        val photo = UUID.randomUUID()
        val uploaded = CloudOperation(
            UUID.randomUUID().toString(), CloudEntity.KIT, kit.toString(), CloudAction.CREATE,
            values = buildJsonObject {
                put("name", "Photo collision fixture")
                put("grade", "HG")
                put("status", "BACKLOG")
            },
        )
        assertTrue(api.push(authorization, CloudPushBatch(listOf(uploaded))).isSuccessful)
        val jpeg = syntheticJpeg(Color.BLUE)
        assertEquals(
            201,
            api.uploadPhoto(
                authorization, kit.toString(), photo.toString().toRequestBody(), "WIP".toRequestBody(), null,
                MultipartBody.Part.createFormData("image", "fixture.jpg", jpeg.toRequestBody("image/jpeg".toMediaType())),
            ).code(),
        )
        assertTrue(api.updateCover(authorization, kit.toString(), "\"1\"", CloudCover(photo.toString())).isSuccessful)
        val cloudFiles = listOf(null, "thumbnail").map { variant ->
            requireNotNull(api.downloadPhoto(authorization, kit.toString(), photo.toString(), variant).body()).use {
                it.bytes()
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (choice in CloudConflictChoice.entries) {
            val isolated = File(context.cacheDir, "photo-collision-${UUID.randomUUID()}")
            assertTrue(isolated.mkdirs())
            val db = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java)
                .addCallback(cloudOutboxCallback)
                .build()
            try {
                val records = CloudSyncCycle(api, RoomCloudSyncStore(db))
                val outbox = RoomCloudOutbox(db)
                val storage = PrivatePhotoStore(isolated, Dispatchers.IO)
                val replacement = PhotoReplacementJournal(isolated, db, Dispatchers.IO)
                val lock = PhotoFileLock()
                val media = RoomCloudPhotoPull(
                    db, storage, lock, CloudPhotoDownloader(api, isolated, Dispatchers.IO), replacement,
                )
                val local = syntheticJpeg(Color.RED)
                storage.write(photo) { local.inputStream() }
                db.kits().insert(
                    KitEntity(
                        kit, "Local fixture", KitGrade.HG, status = KitStatus.BACKLOG,
                        createdAt = 1, updatedAt = 1, coverPhotoId = photo,
                    ),
                )
                val paths = listOf(false, true).map { File(isolated, kitPhotoPath(photo, it)) }
                db.kitPhotos().insert(
                    KitPhotoEntity(
                        photo, kit, KitPhotoType.BOX, null, kitPhotoPath(photo, false), kitPhotoPath(photo, true), 1, 1,
                    ),
                )
                val before = paths.map(File::readBytes)
                assertNotEquals(cloudFiles[0].toList(), before[0].toList())
                outbox.beginCapture(account.id)
                assertEquals(SyncCycleOutcome.COMPLETE, records.run(account.id, authorization) { true })
                val conflicts = RoomCloudConflicts(db)
                val initial = conflicts.observe(account.id).first()
                val kitConflict = initial.single { it.entity == "kit" }
                assertEquals(CloudConflictResult.RESOLVED, conflicts.resolve(account.id, kitConflict, CloudConflictChoice.USE_CLOUD))
                RoomCloudPull(db).applyPending(account.id)
                val collision = conflicts.observe(account.id).first().single { it.entity == "kitPhoto" }
                assertEquals(CloudConflictResult.RESOLVED, conflicts.resolve(account.id, collision, choice))
                if (choice == CloudConflictChoice.KEEP_DEVICE) {
                    assertEquals(SyncCycleOutcome.COMPLETE, media.run(account.id, authorization) { true })
                    paths.forEachIndexed { index, path -> assertArrayEquals(before[index], path.readBytes()) }
                    assertEquals(KitPhotoType.BOX, db.kitPhotos().findById(photo)?.type)
                    assertEquals(photo, db.kits().findById(kit)?.coverPhotoId)
                    assertTrue(db.cloudSyncInbox().find(account.id, "kitPhoto", photo.toString())?.keptLocal == true)
                    continue
                }

                val brokenThumbnail = object : CloudApi by api {
                    override suspend fun downloadPhoto(
                        authorization: String, kitId: String, photoId: String, variant: String?,
                    ): Response<ResponseBody> = if (variant == "thumbnail") {
                        Response.error(503, "temporarily unavailable".toResponseBody())
                    } else {
                        api.downloadPhoto(authorization, kitId, photoId, variant)
                    }
                }
                val interrupted = RoomCloudPhotoPull(
                    db, storage, lock, CloudPhotoDownloader(brokenThumbnail, isolated, Dispatchers.IO), replacement,
                )
                assertEquals(SyncCycleOutcome.RETRY, interrupted.run(account.id, authorization) { true })
                paths.forEachIndexed { index, path -> assertArrayEquals(before[index], path.readBytes()) }
                assertTrue(db.cloudSyncInbox().pendingPhotos(account.id).single().replaceLocalPhoto)

                // Simulate a restart after publishing the pair, before the transaction wrote a receipt.
                val staged = cloudFiles.mapIndexed { index, bytes ->
                    File(isolated, "interrupted-$index").apply { writeBytes(bytes) }
                }
                storage.publishVerified(photo, staged[0], staged[1]) { original ->
                    replacement.preserve(photo, account.id, requireNotNull(collision.remoteRevision), original)
                }
                PhotoReplacementJournal(isolated, db, Dispatchers.IO).recover()
                paths.forEachIndexed { index, path -> assertArrayEquals(before[index], path.readBytes()) }

                assertEquals(SyncCycleOutcome.COMPLETE, media.run(account.id, authorization) { true })
                paths.forEachIndexed { index, path -> assertArrayEquals(cloudFiles[index], path.readBytes()) }
                assertEquals(KitPhotoType.WIP, db.kitPhotos().findById(photo)?.type)
                assertEquals(photo, db.kits().findById(kit)?.coverPhotoId)
                assertNull(db.cloudSyncInbox().find(account.id, "kitPhoto", photo.toString()))
                assertTrue(File(isolated, kitPhotoPath(photo, false)).parentFile?.parentFile?.listFiles().orEmpty().none { it.name.startsWith(".cloud-") })
            } finally {
                db.close()
                isolated.deleteRecursively()
            }
        }
    }

    private class LoseInitialPhotoReceipt(private val api: CloudApi) : CloudApi by api {
        override suspend fun uploadPhoto(
            authorization: String,
            kitId: String,
            photoId: RequestBody,
            type: RequestBody,
            entryId: RequestBody?,
            image: MultipartBody.Part,
        ): Response<CloudPhoto> {
            assertEquals(201, api.uploadPhoto(authorization, kitId, photoId, type, entryId, image).code())
            throw IOException("Synthetic loss of the successful upload response.")
        }
    }

    private class LosePhotoDeleteReceipt(private val api: CloudApi) : CloudApi by api {
        override suspend fun deletePhoto(
            authorization: String,
            kitId: String,
            photoId: String,
            etag: String,
        ): Response<Unit> {
            assertEquals(204, api.deletePhoto(authorization, kitId, photoId, etag).code())
            throw IOException("Synthetic loss of the successful deletion response.")
        }
    }

    private fun syntheticJpeg(color: Int = Color.BLACK): ByteArray {
        val bitmap = Bitmap.createBitmap(48, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return try {
            ByteArrayOutputStream().also {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it))
            }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

}
