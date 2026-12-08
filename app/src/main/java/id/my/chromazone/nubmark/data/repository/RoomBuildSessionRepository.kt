package id.my.chromazone.nubmark.data.repository

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.BuildSessionEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.BuildSession
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.BuildRepository
import id.my.chromazone.nubmark.timer.BuildSessionRepository
import java.util.UUID
import kotlinx.coroutines.flow.map

internal class RoomBuildSessionRepository(
    private val database: NubmarkDatabase,
    private val builds: BuildRepository,
) : BuildSessionRepository {
    private val sessions = database.buildSessions()

    override fun observeSessions(kitId: UUID) = sessions.observeForKit(kitId).map { rows -> rows.map { it.toDomain() } }

    override fun observeDurations() = sessions.observeDurations()

    override suspend fun save(session: BuildSession, completeKit: Boolean): Boolean = database.withTransaction {
        sessions.find(session.id)?.let { return@withTransaction it.toDomain() == session }

        val kit = database.kits().findById(session.kitId) ?: return@withTransaction false
        if (kit.status == KitStatus.WISHLIST || session.durationMs < 0 || session.endedAt < session.startedAt) {
            return@withTransaction false
        }
        if (completeKit && !builds.transition(session.kitId, BuildTransition.COMPLETE, session.endedAt)) {
            return@withTransaction false
        }
        sessions.insert(
            BuildSessionEntity(
                session.id, session.kitId, session.startedAt, session.endedAt, session.durationMs,
                session.note, session.endedAt, session.endedAt,
            ),
        )
        true
    }
}

private fun BuildSessionEntity.toDomain() = BuildSession(id, kitId, startedAt, endedAt, durationMs, note)
