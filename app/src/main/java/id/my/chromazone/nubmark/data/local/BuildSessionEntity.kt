package id.my.chromazone.nubmark.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "build_sessions",
    foreignKeys = [
        ForeignKey(
            entity = KitEntity::class,
            parentColumns = ["id"],
            childColumns = ["kitId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["kitId", "endedAt"])],
)
internal data class BuildSessionEntity(
    @PrimaryKey val id: UUID,
    val kitId: UUID,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
