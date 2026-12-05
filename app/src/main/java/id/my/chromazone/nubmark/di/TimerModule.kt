package id.my.chromazone.nubmark.di

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.PreferencesTimerStateStore
import id.my.chromazone.nubmark.data.repository.RoomBuildSessionRepository
import id.my.chromazone.nubmark.domain.repository.BuildRepository
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import id.my.chromazone.nubmark.timer.BuildSessionRepository
import id.my.chromazone.nubmark.timer.BuildTimer
import id.my.chromazone.nubmark.timer.TimerClock
import id.my.chromazone.nubmark.timer.TimerReading
import id.my.chromazone.nubmark.timer.TimerStateStore
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object TimerModule {
    @Provides
    @Singleton
    fun store(@ApplicationContext context: Context): TimerStateStore = PreferencesTimerStateStore(context)

    @Provides
    @Singleton
    fun sessions(database: NubmarkDatabase, builds: BuildRepository): BuildSessionRepository =
        RoomBuildSessionRepository(database, builds)

    @Provides
    @Singleton
    fun clock(@ApplicationContext context: Context, wall: Clock): TimerClock {
        val bootCount by lazy {
            try {
                Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }
            } catch (_: SecurityException) {
                null
            }
        }
        return TimerClock { TimerReading(wall.millis(), SystemClock.elapsedRealtime(), bootCount) }
    }

    @Provides
    @Singleton
    fun timer(
        store: TimerStateStore,
        sessions: BuildSessionRepository,
        collection: CollectionRepository,
        builds: BuildRepository,
        clock: TimerClock,
    ): BuildTimer = BuildTimer(store, sessions, collection, builds, clock)
}
