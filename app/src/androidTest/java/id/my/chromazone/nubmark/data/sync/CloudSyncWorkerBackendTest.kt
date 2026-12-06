package id.my.chromazone.nubmark.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.EntryPointAccessors
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.Credentials
import id.my.chromazone.nubmark.data.remote.createCloudApi
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.util.UUID
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private suspend fun executeWorker(workManager: WorkManager, accountId: String) {
        val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
            .setInputData(workDataOf(CloudSyncWorker.ACCOUNT to accountId))
            .build()
        workManager.enqueue(request)
        val completed = withTimeout(150_000) {
            workManager.getWorkInfoByIdFlow(request.id).filterNotNull().first { it.state.isFinished }
        }
        assertEquals(WorkInfo.State.SUCCEEDED, completed.state)
    }
}
