package id.my.chromazone.nubmark.domain.model

import java.util.UUID

internal data class Kit(
    val id: UUID,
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
    val coverPhotoId: UUID? = null,
)

internal enum class KitGrade { SD, EG, HG, RG, MG, PG, MGSD, OTHER }

internal enum class KitStatus { WISHLIST, BACKLOG, BUILDING, COMPLETED }
