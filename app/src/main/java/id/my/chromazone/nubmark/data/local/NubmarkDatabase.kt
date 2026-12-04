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
    entities = [KitEntity::class, ExpenseEntity::class, BuildStageEntity::class, BuildLogEntity::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
@TypeConverters(UuidConverters::class)
internal abstract class NubmarkDatabase : RoomDatabase() {
    abstract fun kits(): KitDao
    abstract fun expenses(): ExpenseDao
    abstract fun buildStages(): BuildStageDao
    abstract fun buildLogs(): BuildLogDao

    companion object {
        fun open(context: Context): NubmarkDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                NubmarkDatabase::class.java,
                "nubmark.db",
            ).build()
    }
}

internal class UuidConverters {
    @TypeConverter
    fun fromUuid(value: UUID?): String? = value?.toString()

    @TypeConverter
    fun toUuid(value: String?): UUID? = value?.let(UUID::fromString)
}
