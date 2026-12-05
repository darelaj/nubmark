package id.my.chromazone.nubmark.domain.model

import java.util.UUID

internal data class BuildSession(
    val id: UUID,
    val kitId: UUID,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val note: String? = null,
)
