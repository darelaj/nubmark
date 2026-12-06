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
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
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
        val store = RoomCloudSyncStore(database)
        val cycle = CloudSyncCycle(session.api, store)
        val stillAllowed: suspend () -> Boolean = { accounts.uploadAccess(owner) != null }
        val records = cycle.run(owner, session.authorization, stillAllowed)
        val outcome = if (records == SyncCycleOutcome.COMPLETE && stillAllowed()) {
            RoomCloudPhotoPull(
                database, PrivatePhotoStore(applicationContext.filesDir, Dispatchers.IO),
                dependencies.photoFileLock(),
                CloudPhotoDownloader(session.api, applicationContext.cacheDir, Dispatchers.IO),
            ).run(owner, session.authorization, stillAllowed)
        } else {
            records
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
