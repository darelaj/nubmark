package id.my.chromazone.nubmark.di

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.sync.CloudSyncWorker
import id.my.chromazone.nubmark.data.sync.CloudWorkScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object CloudWorkModule {
    @Provides
    @Singleton
    fun scheduler(@ApplicationContext context: Context, database: NubmarkDatabase): CloudWorkScheduler =
        DebugCloudWorkScheduler(context, RoomCloudOutbox(database))
}

private class DebugCloudWorkScheduler(
    private val context: Context,
    private val outbox: RoomCloudOutbox,
) : CloudWorkScheduler {
    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    override suspend fun enable(accountId: String) {
        outbox.beginCapture(accountId)
        val data = workDataOf(CloudSyncWorker.ACCOUNT to accountId)
        val immediate = OneTimeWorkRequestBuilder<CloudSyncWorker>()
            .setInputData(data)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        val periodic = PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES)
            .setInputData(data)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        val work = WorkManager.getInstance(context)
        work.enqueueUniqueWork(nowKey(accountId), ExistingWorkPolicy.KEEP, immediate)
        work.enqueueUniquePeriodicWork(laterKey(accountId), ExistingPeriodicWorkPolicy.UPDATE, periodic)
    }

    override suspend fun disable(accountId: String) {
        outbox.pauseCapture(accountId)
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(nowKey(accountId))
        work.cancelUniqueWork(laterKey(accountId))
    }

    private fun nowKey(accountId: String): String = "cloud-sync-now-$accountId"

    private fun laterKey(accountId: String): String = "cloud-sync-refresh-$accountId"
}
