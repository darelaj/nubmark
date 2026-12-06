package id.my.chromazone.nubmark.data.sync

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudSyncProgress
import id.my.chromazone.nubmark.data.local.SyncRemoteRevision
import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.cloudJson
import javax.inject.Inject
import kotlinx.coroutines.flow.combine

internal data class CloudConflict(
    val accountId: String,
    val entity: String,
    val recordId: String,
    val remoteRevision: Long?,
    val localGeneration: Long?,
    val deletedInCloud: Boolean,
    val name: String? = null,
    val changedSinceRejection: Boolean = false,
    val keepsLocalCopy: Boolean = false,
)

internal enum class CloudConflictChoice { KEEP_DEVICE, USE_CLOUD }
internal enum class CloudConflictResult { RESOLVED, UPDATED, HAS_CHILD_EDITS, INCOMPATIBLE }

internal class RoomCloudConflicts @Inject constructor(private val database: NubmarkDatabase) {
    private val inbox = database.cloudSyncInbox()
    private val outbox = database.cloudOutbox()
    private val leases = database.cloudSyncProgress()
    private val progress = RoomCloudSyncProgress(database)
    private val pull = RoomCloudPull(database)

    fun observePhotoQueue(accountId: String) = inbox.observePhotoQueue(accountId)

    fun observe(accountId: String) = combine(
        inbox.observeConflicts(accountId),
        outbox.observePending(accountId),
        leases.observeBlocked(accountId),
    ) { incoming, pending, rejected ->
        val local = pending.associateBy { it.entity to it.recordId }
        val conflicts = incoming.associate { change ->
            val key = change.entity to change.recordId
            val remote = cloudJson.decodeFromString<CloudChange>(change.body)
            key to CloudConflict(
                accountId, change.entity, change.recordId, change.revision, local[key]?.generation,
                remote is CloudChange.Tombstone,
                name = if (remote is CloudChange.Kit) remote.record.name
                    else if (change.entity == "kit") database.kits().findById(change.recordId.recordId())?.name
                    else null,
                keepsLocalCopy = remote is CloudChange.Tombstone || local[key] == null ||
                    (remote is CloudChange.Photo && local[key]?.deleted != true),
            )
        }
        val missing = rejected.mapNotNull { lease ->
            val key = lease.entity to lease.recordId
            if (key in conflicts) null else CloudConflict(
                accountId, lease.entity, lease.recordId, null, local[key]?.generation, false,
                changedSinceRejection = (local[key]?.generation ?: 0) > lease.generation,
            )
        }
        (conflicts.values + missing).take(50)
    }

    suspend fun resolve(
        accountId: String,
        selected: CloudConflict,
        choice: CloudConflictChoice,
    ): CloudConflictResult = try {
        database.withTransaction {
            resolveTransaction(accountId, selected, choice)
        }
    } catch (_: IncompatibleResolution) {
        CloudConflictResult.INCOMPATIBLE
    }

    private suspend fun resolveTransaction(
        accountId: String,
        selected: CloudConflict,
        choice: CloudConflictChoice,
    ): CloudConflictResult {
        if (selected.accountId != accountId || outbox.capture()?.accountId != accountId) return CloudConflictResult.UPDATED
        val incoming = inbox.find(accountId, selected.entity, selected.recordId)
        val local = outbox.find(accountId, selected.entity, selected.recordId)
        val lease = leases.lease(accountId, selected.entity, selected.recordId)
        if (incoming?.revision != selected.remoteRevision || local?.generation != selected.localGeneration ||
            (incoming == null && lease?.blocked != true) ||
            (incoming != null && (!incoming.conflict || incoming.keptLocal))
        ) return CloudConflictResult.UPDATED

        val remote = incoming?.let { cloudJson.decodeFromString<CloudChange>(it.body) }
        if (choice == CloudConflictChoice.USE_CLOUD) {
            if (incoming == null) return CloudConflictResult.INCOMPATIBLE
            if (remote is CloudChange.Photo && hasDifferentLocalPhoto(accountId, selected.recordId)) {
                return CloudConflictResult.INCOMPATIBLE
            }
            if (remote is CloudChange.Tombstone && selected.entity == "kit" &&
                outbox.hasPendingChildren(accountId, selected.recordId)
            ) return CloudConflictResult.HAS_CHILD_EDITS
            local?.let {
                outbox.acknowledge(it.accountId, it.entity, it.recordId, it.generation)
            }
            lease?.let { leases.deleteLease(it) }
            val reviewed = incoming.copy(conflict = false)
            inbox.save(reviewed)
            if (selected.entity != "kitPhoto") {
                pull.applyPending(accountId, reviewed)
                if (inbox.find(accountId, selected.entity, selected.recordId) != null) {
                    throw IncompatibleResolution()
                }
            }
        } else if (incoming != null &&
            (remote is CloudChange.Tombstone || local == null || (remote is CloudChange.Photo && !local.deleted))
        ) {
            // Server tombstones keep their UUIDs. Preserve this local copy without reusing that UUID.
            inbox.save(incoming.copy(conflict = true, keptLocal = true))
        } else if (incoming != null) {
            progress.saveRevision(
                SyncRemoteRevision(accountId, selected.entity, selected.recordId, incoming.revision, false),
            )
            lease?.let { leases.deleteLease(it) }
            inbox.remove(incoming)
        } else {
            if (local == null || lease == null || local.generation <= lease.generation) {
                return CloudConflictResult.INCOMPATIBLE
            }
            leases.deleteLease(lease)
        }
        return CloudConflictResult.RESOLVED
    }

    private suspend fun hasDifferentLocalPhoto(accountId: String, recordId: String): Boolean =
        progress.remoteRevision(accountId, "kitPhoto", recordId) == null &&
            database.kitPhotos().findById(recordId.recordId()) != null

    private class IncompatibleResolution : RuntimeException()
}
