package id.my.chromazone.nubmark.data.sync

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudSyncProgress
import id.my.chromazone.nubmark.data.local.SyncOutboxEntity
import id.my.chromazone.nubmark.data.local.SyncPushLease
import id.my.chromazone.nubmark.data.remote.CloudApi
import id.my.chromazone.nubmark.data.remote.CloudPhotoVariant
import id.my.chromazone.nubmark.data.remote.cloudJson
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

internal class RoomCloudPhotoPush(
    private val database: NubmarkDatabase,
    private val storage: PrivatePhotoStore,
    private val fileLock: PhotoFileLock,
    private val api: CloudApi,
    private val io: CoroutineDispatcher,
) {
    private val outbox = database.cloudOutbox()
    private val leases = database.cloudSyncProgress()
    private val progress = RoomCloudSyncProgress(database)

    suspend fun run(
        accountId: String,
        authorization: String,
        retryOnly: Boolean,
        stillAllowed: suspend () -> Boolean,
    ): SyncCycleOutcome = try {
        sendPending(accountId, authorization, retryOnly, stillAllowed)
    } catch (_: IOException) {
        SyncCycleOutcome.RETRY
    } catch (_: SerializationException) {
        SyncCycleOutcome.RETRY
    }

    private suspend fun sendPending(
        accountId: String,
        authorization: String,
        retryOnly: Boolean,
        stillAllowed: suspend () -> Boolean,
    ): SyncCycleOutcome {
        var sent = 0
        for (entry in outbox.pendingPhotoWrites(accountId, retryOnly)) {
            if (!stillAllowed()) return SyncCycleOutcome.COMPLETE
            if (sent == MaxTransfers) {
                return if (retryOnly) SyncCycleOutcome.COMPLETE else SyncCycleOutcome.RETRY
            }
            val lease = prepare(entry) ?: continue
            val mutation = cloudJson.decodeFromString<PhotoMutation>(lease.payload)
            val attempt = if (lease.deleted) {
                if (!stillAllowed()) return SyncCycleOutcome.COMPLETE
                delete(lease, mutation, authorization)
            } else {
                upload(lease, mutation, authorization, stillAllowed)
            }
            when {
                attempt == null -> {
                    // An uncertain upload may still arrive in the feed after the local file was removed.
                    // Hold the old lease for review once the feed has caught up.
                    if (!retryOnly && stillAllowed()) progress.block(lease)
                    continue
                }
                attempt.revision != null -> {
                    if (!progress.acceptReceipt(lease, attempt.revision)) return SyncCycleOutcome.RETRY
                }
                attempt.status == 401 -> return SyncCycleOutcome.AUTH_REQUIRED
                attempt.status == 404 && lease.deleted && retryOnly -> Unit
                attempt.status in HeldStatuses -> progress.block(lease)
                else -> return SyncCycleOutcome.RETRY
            }
            sent++
        }
        return SyncCycleOutcome.COMPLETE
    }

    private suspend fun prepare(entry: SyncOutboxEntity): SyncPushLease? = database.withTransaction {
        val (accountId, entity, recordId, parent, deleted, generation) = entry
        if (outbox.capture()?.accountId != accountId || outbox.find(accountId, entity, recordId) != entry) {
            return@withTransaction null
        }
        leases.lease(accountId, entity, recordId)?.let { return@withTransaction it.takeUnless(SyncPushLease::blocked) }
        val remote = progress.remoteRevision(accountId, entity, recordId)
        if (deleted && (remote == null || remote.deleted)) {
            outbox.acknowledge(accountId, entity, recordId, generation)
            return@withTransaction null
        }
        if (parent == null) return@withTransaction null
        val payload = if (deleted) {
            // Publish any replacement cover before deleting its predecessor in the cloud.
            if (outbox.find(accountId, "kit", parent)?.deleted == false) return@withTransaction null
            PhotoMutation(parent, expectedRevision = requireNotNull(remote).revision)
        } else {
            // The app's photo bytes are immutable. Journal deletion is the only attachment
            // edit and the backend emits its revised photo metadata through the feed.
            if (remote != null) return@withTransaction null
            val kit = progress.remoteRevision(accountId, "kit", parent)
            if (kit == null || kit.deleted) return@withTransaction null
            val photo = database.kitPhotos().find(parent.recordId(), recordId.recordId()) ?: return@withTransaction null
            val entryId = photo.entryId?.toString()
            if (entryId != null) {
                val log = progress.remoteRevision(accountId, "buildLogEntry", entryId)
                if (log == null || log.deleted) return@withTransaction null
            }
            PhotoMutation(parent, photo.type.name, entryId)
        }
        progress.freeze(entry, UUID.randomUUID().toString(), cloudJson.encodeToString(PhotoMutation.serializer(), payload))
    }

    private suspend fun upload(
        lease: SyncPushLease,
        mutation: PhotoMutation,
        authorization: String,
        stillAllowed: suspend () -> Boolean,
    ): TransferReply? = fileLock.mutex.withLock {
        if (!stillAllowed()) return@withLock null
        val file = storage.imageFile(lease.recordId.recordId())
        withContext(io) {
            if (!file.isFile || file.length() !in 1..CloudPhotoVariant.FULL.maxBytes) return@withContext null
            val type = requireNotNull(mutation.type)
            val reply = api.uploadPhoto(
                authorization, mutation.kitId, lease.recordId.toRequestBody(), type.toRequestBody(),
                mutation.entryId?.toRequestBody(),
                MultipartBody.Part.createFormData("image", "image.jpg", file.asRequestBody(Jpeg)),
            )
            reply.errorBody()?.close()
            val photo = reply.body()?.takeIf {
                it.kitId == mutation.kitId && it.id == lease.recordId &&
                    it.type == type && it.entryId == mutation.entryId && it.revision > 0
            }
            TransferReply(reply.code(), photo?.revision)
        }
    }

    private suspend fun delete(
        lease: SyncPushLease,
        mutation: PhotoMutation,
        authorization: String,
    ): TransferReply {
        val revision = requireNotNull(mutation.expectedRevision)
        val reply = api.deletePhoto(authorization, mutation.kitId, lease.recordId, "\"$revision\"")
        reply.errorBody()?.close()
        return TransferReply(reply.code(), if (reply.code() == 204) revision + 1 else null)
    }

    private data class TransferReply(val status: Int, val revision: Long?)

    @Serializable
    private data class PhotoMutation(
        val kitId: String,
        val type: String? = null,
        val entryId: String? = null,
        val expectedRevision: Long? = null,
    )

    private companion object {
        const val MaxTransfers = 8
        val HeldStatuses = setOf(403, 404, 409, 413, 415, 422)
        val Jpeg = "image/jpeg".toMediaType()
    }
}
