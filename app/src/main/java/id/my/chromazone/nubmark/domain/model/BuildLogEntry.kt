package id.my.chromazone.nubmark.domain.model

import java.time.LocalDate
import java.util.UUID

internal data class BuildLogEntry(
    val id: UUID,
    val date: LocalDate,
    val title: String?,
    val body: String,
)
