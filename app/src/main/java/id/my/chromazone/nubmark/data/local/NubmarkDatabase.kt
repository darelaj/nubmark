package id.my.chromazone.nubmark.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.util.UUID

@Database(
    entities = [
        KitEntity::class, ExpenseEntity::class, BuildStageEntity::class, BuildLogEntity::class,
        KitPhotoEntity::class, BuildSessionEntity::class,
        SyncCaptureEntity::class, SyncOutboxEntity::class,
        SyncPushLease::class, SyncRemoteRevision::class, SyncServerCursor::class,
        SyncIncoming::class,
    ],
    version = 11,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
    ],
)
@TypeConverters(UuidConverters::class)
internal abstract class NubmarkDatabase : RoomDatabase() {
    abstract fun kits(): KitDao
    abstract fun expenses(): ExpenseDao
    abstract fun buildStages(): BuildStageDao
    abstract fun buildLogs(): BuildLogDao
    abstract fun kitPhotos(): KitPhotoDao
    abstract fun buildSessions(): BuildSessionDao
    abstract fun backup(): BackupDao
    abstract fun cloudOutbox(): CloudOutboxDao
    abstract fun cloudSyncProgress(): CloudSyncProgressDao
    abstract fun cloudSyncInbox(): CloudSyncInboxDao

    companion object {
        fun open(context: Context): NubmarkDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                NubmarkDatabase::class.java,
                "nubmark.db",
            ).addMigrations(cloudOutboxMigration)
                .addCallback(cloudOutboxCallback)
                .build()
    }
}

internal class UuidConverters {
    @TypeConverter
    fun fromUuid(value: UUID?): String? = value?.toString()

    @TypeConverter
    fun toUuid(value: String?): UUID? = value?.let(UUID::fromString)
}
