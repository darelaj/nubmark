package id.my.chromazone.nubmark.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "kits",
    indices = [Index("status"), Index("grade"), Index("updatedAt")],
)
internal data class KitEntity(
    @PrimaryKey val id: UUID,
    val name: String,
    val grade: KitGrade,
    val series: String? = null,
    val scale: String? = null,
    val status: KitStatus,
    val targetPrice: Long? = null,
    val rating: Int? = null,
    val notes: String? = null,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

internal enum class KitGrade { SD, EG, HG, RG, MG, PG, MGSD, OTHER }

internal enum class KitStatus { WISHLIST, BACKLOG, BUILDING, COMPLETED }
