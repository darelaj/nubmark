package id.my.chromazone.nubmark.data.repository

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.BuildLogEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.BuildLogEntry
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.BuildLogRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.map

internal class RoomBuildLogRepository(private val database: NubmarkDatabase) : BuildLogRepository {
    private val kits = database.kits()
    private val log = database.buildLogs()

    override fun observe(kitId: UUID) = log.observeForKit(kitId).map { rows ->
        rows.map { row ->
            BuildLogEntry(
                id = row.id,
                date = Instant.ofEpochMilli(row.loggedAt).atZone(ZoneOffset.UTC).toLocalDate(),
                title = row.title,
                body = row.body,
            )
        }
    }

    override suspend fun save(
        kitId: UUID,
        entryId: UUID?,
        date: LocalDate,
        title: String?,
        body: String,
        timestamp: Long,
    ): Boolean = database.withTransaction {
        val kit = kits.findById(kitId) ?: return@withTransaction false
        if (kit.status == KitStatus.WISHLIST) return@withTransaction false
        val now = maxOf(kit.updatedAt, timestamp)
        val loggedAt = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        if (entryId == null) {
            log.insert(BuildLogEntity(UUID.randomUUID(), kitId, loggedAt, title, body, now, now))
        } else {
            val existing = log.find(kitId, entryId) ?: return@withTransaction false
            if (existing.loggedAt == loggedAt && existing.title == title && existing.body == body) {
                return@withTransaction true
            }
            log.update(existing.copy(loggedAt = loggedAt, title = title, body = body, updatedAt = maxOf(existing.updatedAt, now)))
        }
        kits.update(kit.copy(updatedAt = now))
        true
    }

    override suspend fun remove(kitId: UUID, entryId: UUID, timestamp: Long): Boolean =
        database.withTransaction {
            val kit = kits.findById(kitId) ?: return@withTransaction false
            if (kit.status == KitStatus.WISHLIST) return@withTransaction false
            val entry = log.find(kitId, entryId) ?: return@withTransaction false
            log.delete(entry)
            kits.update(kit.copy(updatedAt = maxOf(kit.updatedAt, timestamp)))
            true
        }
}
