package id.my.chromazone.nubmark.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.backup.RoomLocalBackupRepository
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.domain.repository.LocalBackupRepository
import id.my.chromazone.nubmark.domain.usecase.LocalBackupUseCases
import id.my.chromazone.nubmark.timer.BuildTimer
import java.time.Clock
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
internal object BackupModule {
    @Provides
    @Singleton
    fun repository(
        database: NubmarkDatabase,
        @ApplicationContext context: Context,
        fileLock: PhotoFileLock,
        clock: Clock,
    ): LocalBackupRepository =
        RoomLocalBackupRepository(
            database, context.filesDir, context.cacheDir, context.noBackupFilesDir, fileLock, Dispatchers.IO, clock,
        )

    @Provides
    fun backup(repository: LocalBackupRepository, timer: BuildTimer): LocalBackupUseCases =
        LocalBackupUseCases(repository, timer)
}
