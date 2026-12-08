package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.repository.BuildLogRepository
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal class BuildLogUseCases(
    private val repository: BuildLogRepository,
    private val clock: Clock,
) {
    fun observe(kitId: UUID) = repository.observe(kitId)

    fun today(): LocalDate = clock.instant().atZone(ZoneId.systemDefault()).toLocalDate()

    suspend fun save(kitId: UUID, entryId: UUID?, date: LocalDate, title: String, body: String): Boolean {
        val note = body.trim()
        if (note.isEmpty()) return false
        return repository.save(kitId, entryId, date, title.trim().ifEmpty { null }, note, clock.millis())
    }

    suspend fun remove(kitId: UUID, entryId: UUID): Boolean =
        repository.remove(kitId, entryId, clock.millis())
}
