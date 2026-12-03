package id.my.chromazone.nubmark.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.repository.RoomCollectionRepository
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object CollectionModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): NubmarkDatabase = NubmarkDatabase.open(context)

    @Provides
    @Singleton
    fun repository(database: NubmarkDatabase): CollectionRepository = RoomCollectionRepository(database)

    @Provides
    fun clock(): Clock = Clock.systemUTC()

    @Provides
    fun collection(repository: CollectionRepository, clock: Clock): CollectionUseCases =
        CollectionUseCases(repository, clock)
}
