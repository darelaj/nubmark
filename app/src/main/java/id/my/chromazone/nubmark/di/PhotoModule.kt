package id.my.chromazone.nubmark.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.repository.RoomKitPhotoRepository
import id.my.chromazone.nubmark.data.storage.BuildCardStore
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.repository.BuildCardRenderer
import id.my.chromazone.nubmark.domain.repository.KitPhotoRepository
import id.my.chromazone.nubmark.domain.usecase.KitPhotoUseCases
import java.time.Clock
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
internal object PhotoModule {
    @Provides
    @Singleton
    fun repository(
        database: NubmarkDatabase,
        @ApplicationContext context: Context,
        fileLock: PhotoFileLock,
    ): KitPhotoRepository = RoomKitPhotoRepository(database, PrivatePhotoStore(context.filesDir, Dispatchers.IO), fileLock)

    @Provides
    fun photoUseCases(repository: KitPhotoRepository, clock: Clock): KitPhotoUseCases =
        KitPhotoUseCases(repository, clock)

    @Provides
    fun buildCardRenderer(@ApplicationContext context: Context, clock: Clock): BuildCardRenderer =
        BuildCardStore(context, clock, Dispatchers.IO)
}
