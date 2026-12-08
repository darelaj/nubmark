package id.my.chromazone.nubmark.data.sync

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.local.RoomCloudSyncProgress
import id.my.chromazone.nubmark.data.local.SyncIncoming
import id.my.chromazone.nubmark.data.local.SyncRemoteRevision
import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.CloudChangePage
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.cloudJson
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.util.UUID

internal class RoomCloudPull(private val database: NubmarkDatabase) {
    private val progress = RoomCloudSyncProgress(database)
    private val outbox = database.cloudOutbox()
    private val capture = RoomCloudOutbox(database)
    private val inbox = database.cloudSyncInbox()

    suspend fun storePage(
        accountId: String,
        requestedCursor: String?,
        page: CloudChangePage,
    ): Boolean = progress.applyPage(accountId, requestedCursor, page.nextCursor) {
        for (change in page.changes) {
            val (recordId, revision) = change.recordKey
            val entity = change.entity.wireName
            val applied = progress.remoteRevision(accountId, entity, recordId)
            val deferred = inbox.find(accountId, entity, recordId)
            if (revision > (applied?.revision ?: 0) && revision > (deferred?.revision ?: 0)) {
                val keptLocal = deferred?.keptLocal == true
                inbox.save(
                    SyncIncoming(
                        accountId, entity, recordId, revision, change.wireBody(),
                        conflict = keptLocal || deferred?.replaceLocalPhoto == true,
                        keptLocal = keptLocal,
                    ),
                )
            }
        }
    }

    suspend fun applyPending(accountId: String, reviewed: SyncIncoming? = null) = database.withTransaction {
        if (outbox.capture()?.accountId != accountId) return@withTransaction
        capture.applyWithoutCapture {
            val pending = reviewed?.let(::listOf) ?: inbox.pending(accountId)
            for (entry in pending) {
                val applied = progress.remoteRevision(accountId, entry.entity, entry.recordId)
                if (applied != null && applied.revision >= entry.revision) {
                    inbox.remove(entry)
                    continue
                }
                val change = cloudJson.decodeFromString<CloudChange>(entry.body)
                val parentId = inbox.parentKit(entry.entity, entry.recordId)
                if (parentId != null && inbox.find(accountId, "kit", parentId)?.conflict == true) continue
                val local = outbox.find(accountId, entry.entity, entry.recordId)
                if (local?.deleted == true && change is CloudChange.Tombstone) {
                    progress.settleKnownDeletion(local, entry.revision)
                    inbox.remove(entry)
                    continue
                }
                if (local != null && !local.deleted && !entry.replaceLocalPhoto && change is CloudChange.Photo &&
                    matchesSyncedPhoto(change, applied)
                ) {
                    outbox.acknowledge(accountId, entry.entity, entry.recordId, local.generation)
                    val leases = database.cloudSyncProgress()
                    leases.lease(accountId, entry.entity, entry.recordId)?.let { leases.deleteLease(it) }
                    progress.saveRevision(SyncRemoteRevision(accountId, entry.entity, entry.recordId, entry.revision, false))
                    inbox.remove(entry)
                    continue
                }
                val deletingParent = change is CloudChange.Tombstone && change.entity == CloudEntity.KIT
                if (local != null || (deletingParent && outbox.hasPendingChildren(accountId, entry.recordId))) {
                    inbox.save(entry.copy(conflict = true, replaceLocalPhoto = false))
                    continue
                }
                if (change.entity == CloudEntity.PHOTO) continue
                val result = try {
                    applyChange(change)
                } catch (_: IllegalArgumentException) {
                    ApplyResult.CONFLICT
                }
                when (result) {
                    ApplyResult.APPLIED -> {
                        progress.saveRevision(
                            SyncRemoteRevision(
                                accountId, entry.entity, entry.recordId, entry.revision,
                                deleted = change is CloudChange.Tombstone,
                            ),
                        )
                        inbox.remove(entry)
                    }
                    ApplyResult.CONFLICT -> inbox.save(entry.copy(conflict = true))
                    ApplyResult.DEFERRED -> Unit
                }
            }
        }
    }

    private suspend fun matchesSyncedPhoto(change: CloudChange.Photo, applied: SyncRemoteRevision?): Boolean {
        if (applied == null || applied.deleted) return false
        val remote = change.record
        val photo = database.kitPhotos().find(remote.kitId.recordId(), remote.id.recordId()) ?: return false
        return photo.type.name == remote.type && photo.entryId?.toString() == remote.entryId
    }

    private suspend fun canLinkKit(id: UUID): Boolean =
        database.kits().findById(id)?.let { it.status != KitStatus.WISHLIST } == true

    private suspend fun applyChange(change: CloudChange): ApplyResult {
        when (change) {
            is CloudChange.Kit -> {
                val id = change.record.id.recordId()
                val existing = database.kits().findById(id)
                if (existing != null && existing.status != KitStatus.WISHLIST &&
                    change.record.status == KitStatus.WISHLIST.name
                ) return ApplyResult.CONFLICT
                val cover = change.record.coverPhotoId?.recordId()?.takeIf {
                    database.kitPhotos().find(id, it) != null
                }
                val record = change.record.toLocal(cover)
                if (existing == null) database.kits().insert(record) else database.kits().update(record)
                if (cover == null && change.record.coverPhotoId != null) return ApplyResult.DEFERRED
            }
            is CloudChange.Stage -> {
                val record = change.record.toLocal()
                if (!canLinkKit(record.kitId)) return ApplyResult.DEFERRED
                val dao = database.buildStages()
                if (dao.find(record.kitId, record.id) == null) dao.insert(listOf(record)) else dao.update(record)
            }
            is CloudChange.Journal -> {
                val record = change.record.toLocal()
                if (!canLinkKit(record.kitId)) return ApplyResult.DEFERRED
                val dao = database.buildLogs()
                if (dao.find(record.kitId, record.id) == null) dao.insert(record) else dao.update(record)
            }
            is CloudChange.Session -> {
                val record = change.record.toLocal()
                if (!canLinkKit(record.kitId)) return ApplyResult.DEFERRED
                val dao = database.buildSessions()
                if (dao.find(record.id) == null) dao.insert(record) else dao.update(record)
            }
            is CloudChange.Expense -> {
                val record = change.record.toLocal()
                val kitId = record.kitId
                if (kitId != null && !canLinkKit(kitId)) return ApplyResult.DEFERRED
                val dao = database.expenses()
                if (kitId != null && record.category == ExpenseCategory.KIT) {
                    val existingPurchase = dao.findKitPurchase(kitId)
                    if (existingPurchase != null && existingPurchase.id != record.id) return ApplyResult.CONFLICT
                }
                if (dao.findById(record.id) == null) dao.insert(record) else dao.update(record)
            }
            is CloudChange.Tombstone -> applyDeletion(change)
            is CloudChange.Photo -> return ApplyResult.DEFERRED
        }
        return ApplyResult.APPLIED
    }

    private suspend fun applyDeletion(change: CloudChange.Tombstone) {
        val id = change.id.recordId()
        when (change.entity) {
            CloudEntity.KIT -> database.kits().deleteById(id)
            CloudEntity.STAGE -> database.buildStages().deleteById(id)
            CloudEntity.JOURNAL -> database.buildLogs().deleteById(id)
            CloudEntity.SESSION -> database.buildSessions().deleteById(id)
            CloudEntity.EXPENSE -> database.expenses().findById(id)?.let { database.expenses().delete(it) }
            CloudEntity.PHOTO -> Unit
        }
    }

    private enum class ApplyResult { APPLIED, CONFLICT, DEFERRED }
}
