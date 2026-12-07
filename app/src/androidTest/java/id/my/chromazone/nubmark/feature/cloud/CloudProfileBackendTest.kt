package id.my.chromazone.nubmark.feature.cloud

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.MainActivity
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.SyncRemoteRevision
import id.my.chromazone.nubmark.data.remote.CloudAction
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudOperation
import id.my.chromazone.nubmark.data.remote.CloudPushBatch
import id.my.chromazone.nubmark.data.remote.Credentials
import id.my.chromazone.nubmark.data.remote.createCloudApi
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.data.sync.CloudSyncWorker
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class CloudProfileBackendTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun profileConsentAndPhotoChoiceReachTheScheduledWorker() = runBlocking {
        val endpoint = InstrumentationRegistry.getArguments().getString("nubmarkWorkerUrl")
        assumeTrue("Requires a fresh QA emulator and disposable backend", !endpoint.isNullOrBlank())
        val url = requireNotNull(endpoint).toHttpUrl()
        require(url.scheme == "http" && url.host == "127.0.0.1" && BuildConfig.CLOUD_URL == endpoint)
        val context = compose.activity.applicationContext
        val dependencies = EntryPointAccessors.fromApplication(context, CloudSyncWorker.Dependencies::class.java)
        val database = dependencies.database()
        assertNull(dependencies.accounts().accountId())
        assertTrue(database.kits().observeAll().first().isEmpty())
        val api = createCloudApi(url)
        val credentials = Credentials("profile-${UUID.randomUUID()}@example.com", "synthetic profile fixture password")
        val owner = requireNotNull(api.register(credentials).body()).id
        val authorization = "Bearer ${requireNotNull(api.login(credentials).body()).accessToken}"
        val kit = UUID.randomUUID()
        val photo = UUID.randomUUID()
        val createKit = CloudOperation(
            UUID.randomUUID().toString(), CloudEntity.KIT, kit.toString(), CloudAction.CREATE,
            values = buildJsonObject {
                put("name", "QA collision kit")
                put("grade", "HG")
                put("status", "BACKLOG")
            },
        )
        assertTrue(api.push(authorization, CloudPushBatch(listOf(createKit))).isSuccessful)
        val cloud = jpeg(Color.BLUE)
        val upload = api.uploadPhoto(
            authorization, kit.toString(), photo.toString().toRequestBody(), "WIP".toRequestBody(), null,
            MultipartBody.Part.createFormData("image", "fixture.jpg", cloud.toRequestBody("image/jpeg".toMediaType())),
        )
        assertEquals(201, upload.code())
        val variants = listOf(null, "thumbnail")
        val cloudFiles = variants.map {
            requireNotNull(api.downloadPhoto(authorization, kit.toString(), photo.toString(), it).body()).use { body ->
                body.bytes()
            }
        }
        val local = jpeg(Color.RED)
        PrivatePhotoStore(context.filesDir, Dispatchers.IO).write(photo) { local.inputStream() }
        database.kits().insert(KitEntity(kit, "QA collision kit", KitGrade.HG, status = KitStatus.BACKLOG, createdAt = 1, updatedAt = 1))
        database.kitPhotos().insert(
            KitPhotoEntity(
                photo, kit, KitPhotoType.BOX, null, kitPhotoPath(photo, false), kitPhotoPath(photo, true), 1, 1,
            ),
        )
        // Start the scenario with a known kit and an unverified local photo at the same UUID.
        database.cloudSyncProgress().saveRemoteRevision(SyncRemoteRevision(owner, "kit", kit.toString(), 1, false))
        val paths = listOf(false, true).map { File(context.filesDir, kitPhotoPath(photo, it)) }
        val originals = paths.map(File::readBytes)

        compose.onNodeWithText(label(R.string.tab_profile)).performClick()
        click(R.string.cloud_title)
        compose.onNodeWithText(label(R.string.cloud_email)).performScrollTo().performTextInput(credentials.email)
        compose.onNodeWithText(label(R.string.cloud_password)).performScrollTo().performTextInput(credentials.password)
        Espresso.closeSoftKeyboard()
        click(R.string.cloud_sign_in)
        awaitText(label(R.string.cloud_review_upload))
        assertNull(database.cloudOutbox().capture()?.accountId)
        click(R.string.cloud_review_upload)
        compose.onNodeWithText(label(R.string.cloud_confirm_upload)).performClick()

        val collision = compose.activity.getString(R.string.cloud_conflict_record, label(R.string.kit_detail_photos), photo.toString().take(8))
        awaitText(collision)
        compose.onNodeWithText(collision).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.cloud_conflict_review_photo)).assertExists()
        paths.forEachIndexed { index, file -> assertArrayEquals(originals[index], file.readBytes()) }
        compose.onNodeWithText(label(R.string.cloud_conflict_use_cloud)).performClick()
        withTimeout(180_000) {
            while (database.cloudSyncProgress().remoteRevision(owner, "kitPhoto", photo.toString()) == null) {
                delay(1_000)
            }
        }
        paths.forEachIndexed { index, file -> assertArrayEquals(cloudFiles[index], file.readBytes()) }
        assertEquals(KitPhotoType.WIP, database.kitPhotos().findById(photo)?.type)
        click(R.string.cloud_sign_out)
        awaitText(label(R.string.cloud_sign_in))
        assertEquals(KitPhotoType.WIP, database.kitPhotos().findById(photo)?.type)
    }

    private fun label(id: Int): String = compose.activity.getString(id)

    private fun click(id: Int) {
        compose.onNodeWithText(label(id)).performScrollTo().performClick()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(timeoutMillis = 150_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun jpeg(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(48, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return try {
            ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
