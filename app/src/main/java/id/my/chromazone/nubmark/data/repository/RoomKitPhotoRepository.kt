package id.my.chromazone.nubmark.data.repository

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.model.KitPhoto
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import id.my.chromazone.nubmark.domain.repository.KitPhotoRepository
import id.my.chromazone.nubmark.domain.repository.PhotoSource
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class RoomKitPhotoRepository(
    private val database: NubmarkDatabase,
    private val storage: PrivatePhotoStore,
    fileLock: PhotoFileLock = PhotoFileLock(),
) : KitPhotoRepository {
    private val kits = database.kits()
    private val photos = database.kitPhotos()
    private val transfers = fileLock.mutex

    override fun observe(kitId: UUID) = photos.observeForKit(kitId).map { rows ->
        rows.map { KitPhoto(it.id, it.type, it.entryId, it.relativePath, it.thumbnailPath) }
    }

    override suspend fun importPhoto(
        kitId: UUID,
        type: KitPhotoType,
        entryId: UUID?,
        source: PhotoSource,
        timestamp: Long,
    ): Boolean = transfers.withLock {
        val owner = kits.findById(kitId) ?: return@withLock false
        if (owner.status == KitStatus.WISHLIST) return@withLock false

        val id = UUID.randomUUID()
        var committed = false
        try {
            storage.write(id, source)
            committed = database.withTransaction {
                val kit = kits.findById(kitId) ?: return@withTransaction false
                if (kit.status == KitStatus.WISHLIST) return@withTransaction false
                if (entryId != null && database.buildLogs().find(kitId, entryId) == null) {
                    return@withTransaction false
                }

                val now = maxOf(timestamp, kit.updatedAt)
                photos.insert(
                    KitPhotoEntity(
                        id = id,
                        kitId = kitId,
                        type = type,
                        entryId = entryId,
                        relativePath = kitPhotoPath(id, thumbnail = false),
                        thumbnailPath = kitPhotoPath(id, thumbnail = true),
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                kits.update(kit.copy(coverPhotoId = kit.coverPhotoId ?: id, updatedAt = now))
                true
            }
            committed
        } finally {
            if (!committed) withContext(NonCancellable) {
                // Cancellation can arrive after Room commits but before the caller resumes.
                val stored = runCatching { photos.find(kitId, id) }
                if (stored.isSuccess && stored.getOrNull() == null) storage.remove(id)
            }
        }
    }

    override suspend fun setCover(kitId: UUID, photoId: UUID, timestamp: Long): Boolean =
        database.withTransaction {
            val kit = kits.findById(kitId) ?: return@withTransaction false
            if (kit.status == KitStatus.WISHLIST || photos.find(kitId, photoId) == null) return@withTransaction false
            if (kit.coverPhotoId != photoId) {
                kits.update(kit.copy(coverPhotoId = photoId, updatedAt = maxOf(timestamp, kit.updatedAt)))
            }
            true
        }

    override suspend fun remove(kitId: UUID, photoId: UUID, timestamp: Long): Boolean = transfers.withLock {
        val removed = database.withTransaction {
            val kit = kits.findById(kitId) ?: return@withTransaction false
            val photo = photos.find(kitId, photoId) ?: return@withTransaction false
            if (kit.status == KitStatus.WISHLIST) return@withTransaction false

            photos.delete(photo)
            val cover = if (kit.coverPhotoId == photoId) photos.latestId(kitId) else kit.coverPhotoId
            kits.update(kit.copy(coverPhotoId = cover, updatedAt = maxOf(timestamp, kit.updatedAt)))
            true
        }
        if (removed) storage.remove(photoId)
        removed
    }

    override suspend fun cleanOrphans() = transfers.withLock {
        storage.cleanOrphans(photos.allIds().toSet())
    }
}
