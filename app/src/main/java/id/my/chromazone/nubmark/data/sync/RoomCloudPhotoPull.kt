package id.my.chromazone.nubmark.data.sync

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.local.RoomCloudSyncProgress
import id.my.chromazone.nubmark.data.local.SyncIncoming
import id.my.chromazone.nubmark.data.local.SyncRemoteRevision
import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.CloudPhoto
import id.my.chromazone.nubmark.data.remote.cloudJson
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PhotoReplacementJournal
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import java.io.File
import java.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class RoomCloudPhotoPull(
    private val database: NubmarkDatabase,
    private val storage: PrivatePhotoStore,
    private val fileLock: PhotoFileLock,
    private val downloader: CloudPhotoDownloader,
    private val replacement: PhotoReplacementJournal,
) {
    private val inbox = database.cloudSyncInbox()
    private val outbox = database.cloudOutbox()
    private val photos = database.kitPhotos()
    private val capture = RoomCloudOutbox(database)
    private val progress = RoomCloudSyncProgress(database)
    private val pull = RoomCloudPull(database)

    suspend fun run(
        accountId: String,
        authorization: String,
        stillAllowed: suspend () -> Boolean,
    ): SyncCycleOutcome {
        var attempted = 0
        var retry = false
        for (entry in inbox.pendingPhotos(accountId)) {
            if (!stillAllowed()) return SyncCycleOutcome.COMPLETE
            if (attempted == MaxTransfers) return SyncCycleOutcome.RETRY
            when (val change = cloudJson.decodeFromString<CloudChange>(entry.body)) {
                is CloudChange.Tombstone -> delete(entry)
                is CloudChange.Photo -> {
                    val record = change.record.toLocal()
                    if (!isCurrent(entry, record.kitId.toString()) || !readyForPhoto(record)) continue
                    attempted++
                    val existing = photos.findById(record.id)
                    val result = if (requiresReview(entry, existing, record) ||
                        (existing != null && !entry.replaceLocalPhoto && storage.hasFiles(record.id))
                    ) {
                        applyPhoto(entry, record)
                        SyncCycleOutcome.COMPLETE
                    } else {
                        downloader.download(authorization, change.record, stillAllowed) { image, thumbnail ->
                            applyPhoto(entry, record, image, thumbnail)
                        }
                    }
                    if (result == SyncCycleOutcome.AUTH_REQUIRED) return result
                    retry = retry || result == SyncCycleOutcome.RETRY
                }
                else -> error("Expected a photo change.")
            }
        }
        if (stillAllowed()) pull.applyPending(accountId)
        return if (retry) SyncCycleOutcome.RETRY else SyncCycleOutcome.COMPLETE
    }

    private suspend fun readyForPhoto(record: KitPhotoEntity): Boolean {
        val kit = database.kits().findById(record.kitId) ?: return false
        if (kit.status == KitStatus.WISHLIST) return false
        return record.entryId == null || database.buildLogs().find(record.kitId, record.entryId) != null
    }

    private suspend fun isCurrent(entry: SyncIncoming, parentKitId: String?): Boolean =
        outbox.capture()?.accountId == entry.accountId &&
            inbox.find(entry.accountId, entry.entity, entry.recordId) == entry &&
            outbox.find(entry.accountId, entry.entity, entry.recordId) == null &&
            (parentKitId == null || !hasHeldDeletion(entry.accountId, parentKitId)) &&
            inbox.parentKit(entry.entity, entry.recordId)?.let { previous ->
                previous == parentKitId || !hasHeldDeletion(entry.accountId, previous)
            } != false

    private suspend fun hasHeldDeletion(accountId: String, kitId: String): Boolean {
        val parent = inbox.find(accountId, "kit", kitId) ?: return false
        return parent.conflict && cloudJson.decodeFromString<CloudChange>(parent.body) is CloudChange.Tombstone
    }

    private suspend fun applyPhoto(
        entry: SyncIncoming,
        record: KitPhotoEntity,
        image: File? = null,
        thumbnail: File? = null,
    ) = fileLock.mutex.withLock {
        var published = false
        try {
            database.withTransaction {
                if (!isCurrent(entry, record.kitId.toString()) || !readyForPhoto(record)) return@withTransaction
                val existing = photos.findById(record.id)
                if (requiresReview(entry, existing, record)) {
                    inbox.save(entry.copy(conflict = true))
                    return@withTransaction
                }
                if (entry.replaceLocalPhoto || !storage.hasFiles(record.id)) {
                    if (image == null || thumbnail == null) return@withTransaction
                    published = true
                    storage.publishVerified(record.id, image, thumbnail) { original ->
                        if (entry.replaceLocalPhoto) {
                            replacement.preserve(record.id, entry.accountId, entry.revision, original)
                        }
                    }
                    if (entry.replaceLocalPhoto) replacement.flushPublished(record.id)
                }
                capture.applyWithoutCapture {
                    if (existing != null && existing.kitId != record.kitId) clearCover(existing)
                    if (existing == null) photos.insert(record) else photos.update(record)
                }
                finalizeChange(entry, deleted = false)
            }
        } finally {
            if (published) withContext(NonCancellable) {
                if (entry.replaceLocalPhoto) replacement.recover()
                val stored = runCatching { photos.findById(record.id) }
                if (stored.isSuccess && stored.getOrNull() == null) storage.remove(record.id)
            }
        }
    }

    private suspend fun delete(entry: SyncIncoming) = fileLock.mutex.withLock {
        val id = entry.recordId.recordId()
        val applied = database.withTransaction {
            val photo = photos.findById(id)
            if (!isCurrent(entry, photo?.kitId?.toString())) return@withTransaction false
            capture.applyWithoutCapture {
                if (photo != null) {
                    clearCover(photo)
                    photos.delete(photo)
                }
            }
            finalizeChange(entry, deleted = true)
            true
        }
        if (applied) storage.remove(id)
    }

    private suspend fun requiresReview(
        entry: SyncIncoming,
        existing: KitPhotoEntity?,
        incoming: KitPhotoEntity,
    ): Boolean = existing != null && !entry.replaceLocalPhoto &&
        (existing.kitId != incoming.kitId ||
            progress.remoteRevision(entry.accountId, entry.entity, entry.recordId)?.deleted != false)

    private suspend fun clearCover(photo: KitPhotoEntity) {
        val kit = database.kits().findById(photo.kitId)
        if (kit?.coverPhotoId == photo.id) database.kits().update(kit.copy(coverPhotoId = null))
    }

    private suspend fun finalizeChange(entry: SyncIncoming, deleted: Boolean) {
        progress.saveRevision(SyncRemoteRevision(entry.accountId, entry.entity, entry.recordId, entry.revision, deleted))
        inbox.remove(entry)
    }

    private companion object {
        const val MaxTransfers = 8
    }
}

private fun CloudPhoto.toLocal(): KitPhotoEntity {
    val uuid = id.recordId()
    return KitPhotoEntity(
        uuid, kitId.recordId(), KitPhotoType.valueOf(type), entryId?.recordId(),
        kitPhotoPath(uuid, thumbnail = false), kitPhotoPath(uuid, thumbnail = true),
        Instant.parse(createdAt).toEpochMilli(), Instant.parse(updatedAt).toEpochMilli(),
    )
}
