package id.my.chromazone.nubmark.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "build_logs",
    foreignKeys = [
        ForeignKey(
            entity = KitEntity::class,
            parentColumns = ["id"],
            childColumns = ["kitId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("kitId", "loggedAt")],
)
internal data class BuildLogEntity(
    @PrimaryKey val id: UUID,
    val kitId: UUID,
    val loggedAt: Long,
    val title: String?,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
)
