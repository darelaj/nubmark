package id.my.chromazone.nubmark.data.sync

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudSyncProgress
import id.my.chromazone.nubmark.data.local.SyncOutboxEntity
import id.my.chromazone.nubmark.data.local.SyncPushLease
import id.my.chromazone.nubmark.data.remote.CloudAction
import id.my.chromazone.nubmark.data.remote.CloudChangePage
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudOperation
import id.my.chromazone.nubmark.data.remote.cloudJson
import java.util.UUID
import kotlinx.serialization.json.JsonObject

internal class RoomCloudSyncStore(private val database: NubmarkDatabase) : CloudSyncStore {
    private val outbox = database.cloudOutbox()
    private val leases = database.cloudSyncProgress()
    private val progress = RoomCloudSyncProgress(database)
    private val pull = RoomCloudPull(database)

    override suspend fun nextPush(accountId: String, retryOnly: Boolean): PreparedCloudPush? =
        database.withTransaction {
            if (outbox.capture()?.accountId != accountId) return@withTransaction null
            // Local-only deletions can be discarded once the server's feed is caught up.
            repeat(16) {
                val entry = outbox.nextForPush(accountId, retryOnly) ?: return@withTransaction null
                val previous = leases.lease(accountId, entry.entity, entry.recordId)
                if (previous != null) return@withTransaction previous.prepared()
                val remote = progress.remoteRevision(accountId, entry.entity, entry.recordId)
                if (entry.deleted && (remote == null || remote.deleted)) {
                    outbox.acknowledge(accountId, entry.entity, entry.recordId, entry.generation)
                } else {
                    val action = when {
                        entry.deleted -> CloudAction.DELETE
                        remote == null -> CloudAction.CREATE
                        else -> CloudAction.UPDATE
                    }
                    val kind = CloudEntity.entries.first { it.wireName == entry.entity }
                    val values = if (entry.deleted) null else {
                        values(entry, kind, action) ?: return@withTransaction null
                    }
                    val operation = CloudOperation(
                        operationId = UUID.randomUUID().toString(),
                        entity = kind,
                        recordId = entry.recordId,
                        action = action,
                        parentKitId = entry.parentKitId.takeIf { kind in ChildKinds },
                        expectedRevision = remote?.revision,
                        values = values,
                    )
                    return@withTransaction progress.freeze(
                        entry, operation.operationId, cloudJson.encodeToString(CloudOperation.serializer(), operation),
                    )?.prepared()
                }
            }
            null
        }

    override suspend fun accept(lease: SyncPushLease, revision: Long): Boolean = database.withTransaction {
        val retainCover = lease.entity == "kit" && lease.prepared().operation.action == CloudAction.CREATE &&
            database.kits().findById(lease.recordId.recordId())?.coverPhotoId?.let {
                !isDeviceOnlyPhoto(lease.accountId, it)
            } == true
        progress.acceptReceipt(lease, revision, retainEntry = retainCover)
    }

    suspend fun hasReadyPush(accountId: String): Boolean = outbox.nextForPush(accountId, retryOnly = false) != null

    override suspend fun block(lease: SyncPushLease) = progress.block(lease)

    override suspend fun cursor(accountId: String): String? = progress.cursor(accountId)

    override suspend fun storePage(accountId: String, cursor: String?, page: CloudChangePage): Boolean =
        pull.storePage(accountId, cursor, page)

    override suspend fun applyPending(accountId: String) = pull.applyPending(accountId)

    private fun SyncPushLease.prepared() = PreparedCloudPush(
        this, cloudJson.decodeFromString<CloudOperation>(payload),
    )

    private suspend fun values(entry: SyncOutboxEntity, kind: CloudEntity, action: CloudAction): JsonObject? {
        val id = entry.recordId.recordId()
        val parent = entry.parentKitId?.recordId()
        return when (kind) {
            CloudEntity.KIT -> database.kits().findById(id)?.let { kit ->
                val keptLocal = kit.coverPhotoId?.let { isDeviceOnlyPhoto(entry.accountId, it) } == true
                kit.cloudValues(includeCover = action == CloudAction.UPDATE && !keptLocal)
            }
            CloudEntity.STAGE -> parent?.let { database.buildStages().find(it, id) }?.cloudValues()
            CloudEntity.JOURNAL -> parent?.let { database.buildLogs().find(it, id) }?.cloudValues()
            CloudEntity.SESSION -> database.buildSessions().find(id)?.cloudValues()
            CloudEntity.EXPENSE -> database.expenses().findById(id)?.cloudValues(action == CloudAction.CREATE)
            CloudEntity.PHOTO -> null
        }
    }

    private suspend fun isDeviceOnlyPhoto(accountId: String, id: UUID): Boolean =
        database.cloudSyncInbox().find(accountId, "kitPhoto", id.toString())?.keptLocal == true

    private companion object {
        val ChildKinds = setOf(CloudEntity.STAGE, CloudEntity.JOURNAL, CloudEntity.SESSION)
    }
}
