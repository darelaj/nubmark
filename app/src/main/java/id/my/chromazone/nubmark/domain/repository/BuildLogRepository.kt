package id.my.chromazone.nubmark.domain.repository

import id.my.chromazone.nubmark.domain.model.BuildLogEntry
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal interface BuildLogRepository {
    fun observe(kitId: UUID): Flow<List<BuildLogEntry>>

    suspend fun save(
        kitId: UUID,
        entryId: UUID?,
        date: LocalDate,
        title: String?,
        body: String,
        timestamp: Long,
    ): Boolean

    suspend fun remove(kitId: UUID, entryId: UUID, timestamp: Long): Boolean
}
