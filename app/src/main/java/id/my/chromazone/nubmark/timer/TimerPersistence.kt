package id.my.chromazone.nubmark.timer

import id.my.chromazone.nubmark.domain.model.BuildSession
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal interface TimerStateStore {
    val state: Flow<ActiveTimer?>
    suspend fun write(timer: ActiveTimer?)
}

internal interface BuildSessionRepository {
    fun observeSessions(kitId: UUID): Flow<List<BuildSession>>
    fun observeDurations(): Flow<List<Long>>
    suspend fun save(session: BuildSession, completeKit: Boolean): Boolean
}
