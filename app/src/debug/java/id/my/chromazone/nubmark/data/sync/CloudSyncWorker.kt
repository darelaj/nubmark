package id.my.chromazone.nubmark.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.remote.CloudAccounts
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PhotoReplacementJournal
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CloudSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = runLock.withLock {
        val owner = inputData.getString(ACCOUNT) ?: return@withLock Result.success()
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        val accounts = dependencies.accounts()
        if (accounts.uploadAccess(owner) == null) return@withLock Result.success()
        when (accounts.refreshExpiredSession(expectedAccountId = owner)) {
            null -> Unit
            CloudAccountIssue.REJECTED, CloudAccountIssue.UNAVAILABLE -> return@withLock Result.success()
            else -> return@withLock Result.retry()
        }
        val session = accounts.uploadAccess(owner) ?: return@withLock Result.success()
        val database = dependencies.database()
        val storage = PrivatePhotoStore(applicationContext.filesDir, Dispatchers.IO)
        val lock = dependencies.photoFileLock()
        val replacement = PhotoReplacementJournal(applicationContext.filesDir, database, Dispatchers.IO)
        try {
            lock.mutex.withLock { replacement.recover() }
        } catch (_: IOException) {
            return@withLock Result.retry()
        }
        val push = RoomCloudPhotoPush(database, storage, lock, session.api, Dispatchers.IO)
        val pull = RoomCloudPhotoPull(
            database, storage, lock, CloudPhotoDownloader(session.api, applicationContext.cacheDir, Dispatchers.IO), replacement,
        )
        val store = RoomCloudSyncStore(database)
        val cycle = CloudSyncCycle(session.api, store)
        val stillAllowed: suspend () -> Boolean = { accounts.uploadAccess(owner) != null }
        val phases = listOf<suspend () -> SyncCycleOutcome>(
            { push.run(owner, session.authorization, retryOnly = true, stillAllowed = stillAllowed) },
            { cycle.run(owner, session.authorization, stillAllowed) },
            { pull.run(owner, session.authorization, stillAllowed) },
            { push.run(owner, session.authorization, retryOnly = false, stillAllowed = stillAllowed) },
        )
        var outcome = SyncCycleOutcome.COMPLETE
        for (runPhase in phases) {
            if (outcome != SyncCycleOutcome.COMPLETE || !stillAllowed()) break
            outcome = runPhase()
        }
        if (outcome == SyncCycleOutcome.COMPLETE && stillAllowed() && store.hasReadyPush(owner)) {
            outcome = cycle.run(owner, session.authorization, stillAllowed)
            if (outcome == SyncCycleOutcome.COMPLETE && stillAllowed()) {
                outcome = push.run(owner, session.authorization, retryOnly = false, stillAllowed = stillAllowed)
            }
        }
        when (outcome) {
            SyncCycleOutcome.COMPLETE -> Result.success()
            SyncCycleOutcome.RETRY -> Result.retry()
            SyncCycleOutcome.AUTH_REQUIRED -> when (accounts.refreshExpiredSession(force = true, expectedAccountId = owner)) {
                CloudAccountIssue.REJECTED, CloudAccountIssue.UNAVAILABLE -> Result.success()
                else -> Result.retry()
            }
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Dependencies {
        fun accounts(): CloudAccounts
        fun database(): NubmarkDatabase
        fun photoFileLock(): PhotoFileLock
    }

    internal companion object {
        const val ACCOUNT = "cloudAccount"
        private val runLock = Mutex()
    }
}
