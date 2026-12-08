package id.my.chromazone.nubmark.feature.kitdetail

import id.my.chromazone.nubmark.domain.model.BuildLogEntry
import java.time.LocalDate
import java.util.UUID

internal data class JournalEditor(
    val entryId: UUID? = null,
    val date: LocalDate,
    val title: String = "",
    val body: String = "",
    val saving: Boolean = false,
    val failed: Boolean = false,
)

internal sealed interface JournalEvent {
    data object Add : JournalEvent
    data class Edit(val entry: BuildLogEntry) : JournalEvent
    data class ChangeDate(val date: LocalDate) : JournalEvent
    data class ChangeTitle(val title: String) : JournalEvent
    data class ChangeBody(val body: String) : JournalEvent
    data object Save : JournalEvent
    data object Remove : JournalEvent
    data object Close : JournalEvent
}
