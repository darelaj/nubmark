package id.my.chromazone.nubmark.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.repository.RoomBuildLogRepository
import id.my.chromazone.nubmark.data.repository.RoomBuildRepository
import id.my.chromazone.nubmark.data.repository.RoomCollectionRepository
import id.my.chromazone.nubmark.data.repository.RoomExpenseRepository
import id.my.chromazone.nubmark.domain.repository.BuildLogRepository
import id.my.chromazone.nubmark.domain.repository.BuildRepository
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.domain.repository.ExpenseRepository
import id.my.chromazone.nubmark.domain.usecase.BuildLogUseCases
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.ExpenseUseCases
import id.my.chromazone.nubmark.domain.usecase.StatisticsUseCases
import id.my.chromazone.nubmark.timer.BuildSessionRepository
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
    @Singleton
    fun expenseRepository(database: NubmarkDatabase): ExpenseRepository = RoomExpenseRepository(database)

    @Provides
    fun expenses(repository: ExpenseRepository, clock: Clock): ExpenseUseCases = ExpenseUseCases(repository, clock)

    @Provides
    fun statistics(
        collection: CollectionRepository,
        sessions: BuildSessionRepository,
        expenses: ExpenseUseCases,
    ): StatisticsUseCases = StatisticsUseCases(collection, sessions, expenses)

    @Provides
    @Singleton
    fun buildRepository(database: NubmarkDatabase): BuildRepository = RoomBuildRepository(database)

    @Provides
    fun build(repository: BuildRepository, clock: Clock): BuildUseCases = BuildUseCases(repository, clock)

    @Provides
    @Singleton
    fun buildLogRepository(database: NubmarkDatabase): BuildLogRepository = RoomBuildLogRepository(database)

    @Provides
    fun buildLog(repository: BuildLogRepository, clock: Clock): BuildLogUseCases = BuildLogUseCases(repository, clock)

    @Provides
    fun clock(): Clock = Clock.systemUTC()

    @Provides
    fun collection(repository: CollectionRepository, clock: Clock): CollectionUseCases =
        CollectionUseCases(repository, clock)
}
