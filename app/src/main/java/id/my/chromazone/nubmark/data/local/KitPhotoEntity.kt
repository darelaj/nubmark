package id.my.chromazone.nubmark.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import java.util.UUID

@Entity(
    tableName = "kit_photos",
    foreignKeys = [
        ForeignKey(
            entity = KitEntity::class,
            parentColumns = ["id"],
            childColumns = ["kitId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = BuildLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("kitId", "createdAt"), Index("entryId")],
)
internal data class KitPhotoEntity(
    @PrimaryKey val id: UUID,
    val kitId: UUID,
    val type: KitPhotoType,
    val entryId: UUID?,
    val relativePath: String,
    val thumbnailPath: String,
    val createdAt: Long,
    val updatedAt: Long,
)
