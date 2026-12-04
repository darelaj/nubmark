package id.my.chromazone.nubmark.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import java.util.UUID

@Entity(
    tableName = "build_stages",
    foreignKeys = [
        ForeignKey(
            entity = KitEntity::class,
            parentColumns = ["id"],
            childColumns = ["kitId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("kitId", "position")],
)
internal data class BuildStageEntity(
    @PrimaryKey val id: UUID,
    val kitId: UUID,
    val template: StageTemplate,
    val name: String? = null,
    val position: Int,
    val state: StageState = StageState.TODO,
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
