package id.my.chromazone.nubmark.data.sync

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.EntryPointAccessors
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.local.cloudOutboxCallback
import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.Credentials
import id.my.chromazone.nubmark.data.remote.createCloudApi
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.net.ServerSocket
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudSyncWorkerBackendTest {
    @Test
    fun realWorkManagerExecutesTheDebugWorkerOnlyAfterPersistedConsent() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val endpoint = args.getString("nubmarkWorkerUrl")
        assumeTrue("Requires the configured debug app and disposable backend", !endpoint.isNullOrBlank())
        val url = requireNotNull(endpoint).toHttpUrl()
        require(url.scheme == "http" && url.host == "127.0.0.1" && BuildConfig.CLOUD_URL == endpoint)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dependencies = EntryPointAccessors.fromApplication(context, CloudSyncWorker.Dependencies::class.java)
        val accounts = dependencies.accounts()
        assertNull(accounts.restore())
        assertNull(accounts.accountId())
        val database = dependencies.database()
        assertTrue("Requires fresh disposable app data", database.kits().observeAll().first().isEmpty())

        val fixtures = createCloudApi(url)
        val email = "worker-${UUID.randomUUID()}@example.com"
        val password = "synthetic WorkManager fixture password"
        val credentials = Credentials(email, password)
        val account = requireNotNull(fixtures.register(credentials).body())
        val session = requireNotNull(fixtures.login(credentials).body())
        val authorization = "Bearer ${session.accessToken}"
        assertNull(accounts.signIn(email, password))
        val workManager = WorkManager.getInstance(context)
        val outbox = RoomCloudOutbox(database)
        val fixtureKit = UUID.randomUUID()
        try {
            database.kits().insert(
                KitEntity(fixtureKit, "Worker fixture", KitGrade.HG, status = KitStatus.BACKLOG, createdAt = 1, updatedAt = 1),
            )
            executeWorker(workManager, account.id)
            val beforeConsent = requireNotNull(fixtures.changes(authorization).body())
            assertTrue(beforeConsent.changes.isEmpty())
            assertNull(accounts.uploadAccess(account.id))

            assertNull(accounts.setUploadConsent(true))
            outbox.beginCapture(account.id)
            executeWorker(workManager, account.id)
            val afterConsent = requireNotNull(fixtures.changes(authorization).body())
            assertTrue(afterConsent.changes.any { it is CloudChange.Kit && it.record.id == fixtureKit.toString() })
            assertFalse(outbox.pending(account.id).any { it.recordId == fixtureKit.toString() })
            assertNull(accounts.signOut())
            assertNotNull(database.kits().findById(fixtureKit))
            assertNull(accounts.uploadAccess(account.id))
        } finally {
            accounts.signOut()
            outbox.pauseCapture(account.id)
            database.kits().deleteById(fixtureKit)
        }
        Unit
    }

    @Test
    fun offlineEditSurvivesAnOutageAndExpiredAccessBeforeAnotherClientReadsIt() = runBlocking {
        val endpoint = InstrumentationRegistry.getArguments().getString("nubmarkWorkerUrl")
        assumeTrue("Requires the configured debug app and disposable recovery fixture", !endpoint.isNullOrBlank())
        val url = requireNotNull(endpoint).toHttpUrl()
        require(url.scheme == "http" && url.host == "127.0.0.1" && BuildConfig.CLOUD_URL == endpoint)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dependencies = EntryPointAccessors.fromApplication(context, CloudSyncWorker.Dependencies::class.java)
        val accounts = dependencies.accounts()
        val writer = dependencies.database()
        val api = createCloudApi(url)
        val credentials = Credentials("retry-${UUID.randomUUID()}@example.com", "synthetic recovery password")
        assertNull(accounts.register(credentials.email, credentials.password))
        val owner = requireNotNull(accounts.accountId())
        assertNull(accounts.setUploadConsent(true))
        val originalSession = requireNotNull(accounts.uploadAccess(owner))
        val readerAuthorization = "Bearer ${requireNotNull(api.login(credentials).body()).accessToken}"
        val readerName = "recovery-reader-${UUID.randomUUID()}.db"
        val reader = Room.databaseBuilder(context, NubmarkDatabase::class.java, readerName)
            .addCallback(cloudOutboxCallback)
            .build()
        val kitId = UUID.randomUUID()
        val writerOutbox = RoomCloudOutbox(writer)
        try {
            RoomCloudOutbox(reader).beginCapture(owner)
            writerOutbox.beginCapture(owner)
            val original = KitEntity(
                kitId, "Before disconnect", KitGrade.HG, status = KitStatus.BACKLOG, createdAt = 1, updatedAt = 1,
            )
            writer.kits().insert(original)
            val writerCycle = CloudSyncCycle(api, RoomCloudSyncStore(writer))
            val readerCycle = CloudSyncCycle(createCloudApi(url), RoomCloudSyncStore(reader))
            assertEquals(SyncCycleOutcome.COMPLETE, writerCycle.run(owner, originalSession.authorization) { true })
            assertEquals(SyncCycleOutcome.COMPLETE, readerCycle.run(owner, readerAuthorization) { true })
            assertEquals(original.name, reader.kits().findById(kitId)?.name)

            val disconnected = ServerSocket(0).use { url.newBuilder().port(it.localPort).build() }
            val localEdit = original.copy(name = "Edited offline", updatedAt = 2)
            writer.kits().update(localEdit)
            val offlineCycle = CloudSyncCycle(createCloudApi(disconnected), RoomCloudSyncStore(writer))
            assertEquals(SyncCycleOutcome.RETRY, offlineCycle.run(owner, originalSession.authorization) { true })
            assertEquals(localEdit.name, writer.kits().findById(kitId)?.name)
            assertTrue(writerOutbox.pending(owner).any { it.recordId == kitId.toString() })

            fixtureEvent(url, "unavailable", originalSession.authorization)
            assertEquals(SyncCycleOutcome.RETRY, writerCycle.run(owner, originalSession.authorization) { true })
            val frozen = requireNotNull(writer.cloudSyncProgress().lease(owner, "kit", kitId.toString()))
            assertEquals(SyncCycleOutcome.COMPLETE, readerCycle.run(owner, readerAuthorization) { true })
            assertEquals(original.name, reader.kits().findById(kitId)?.name)

            fixtureEvent(url, "available", originalSession.authorization)
            fixtureEvent(url, "expire", originalSession.authorization)
            assertEquals(SyncCycleOutcome.AUTH_REQUIRED, writerCycle.run(owner, originalSession.authorization) { true })
            assertEquals(frozen, writer.cloudSyncProgress().lease(owner, "kit", kitId.toString()))
            executeWorker(WorkManager.getInstance(context), owner)
            val renewed = requireNotNull(accounts.uploadAccess(owner))
            assertNotEquals(originalSession.authorization, renewed.authorization)
            assertTrue(writerOutbox.pending(owner).isEmpty())
            assertEquals(SyncCycleOutcome.COMPLETE, readerCycle.run(owner, readerAuthorization) { true })
            assertEquals(localEdit.name, reader.kits().findById(kitId)?.name)
            assertEquals(2L, reader.cloudSyncProgress().remoteRevision(owner, "kit", kitId.toString())?.revision)
        } finally {
            accounts.signOut()
            writerOutbox.pauseCapture(owner)
            writer.kits().deleteById(kitId)
            reader.close()
            context.deleteDatabase(readerName)
        }
        Unit
    }

    private suspend fun fixtureEvent(url: HttpUrl, event: String, authorization: String) =
        withContext(Dispatchers.IO) {
            val target = url.newBuilder().addPathSegments("__fixture/auth/$event").build()
            val request = Request.Builder().url(target).header("Authorization", authorization)
                .post(ByteArray(0).toRequestBody()).build()
            OkHttpClient().newCall(request).execute().use { assertEquals(204, it.code) }
        }

    private suspend fun executeWorker(workManager: WorkManager, accountId: String) {
        val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
            .setInputData(workDataOf(CloudSyncWorker.ACCOUNT to accountId))
            .build()
        workManager.enqueue(request)
        val completed = withTimeout(220_000) {
            workManager.getWorkInfoByIdFlow(request.id).filterNotNull().first { it.state.isFinished }
        }
        assertEquals(WorkInfo.State.SUCCEEDED, completed.state)
    }
}
