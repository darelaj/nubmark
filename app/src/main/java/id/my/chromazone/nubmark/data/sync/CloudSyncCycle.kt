package id.my.chromazone.nubmark.data.sync

import id.my.chromazone.nubmark.data.local.SyncPushLease
import id.my.chromazone.nubmark.data.remote.CloudApi
import id.my.chromazone.nubmark.data.remote.CloudChangePage
import id.my.chromazone.nubmark.data.remote.CloudOperation
import id.my.chromazone.nubmark.data.remote.CloudPushBatch
import java.io.IOException
import kotlinx.serialization.SerializationException

internal data class PreparedCloudPush(val lease: SyncPushLease, val operation: CloudOperation)

internal interface CloudSyncStore {
    suspend fun nextPush(accountId: String, retryOnly: Boolean): PreparedCloudPush?
    suspend fun accept(lease: SyncPushLease, revision: Long): Boolean
    suspend fun block(lease: SyncPushLease)
    suspend fun cursor(accountId: String): String?
    suspend fun storePage(accountId: String, cursor: String?, page: CloudChangePage): Boolean
    suspend fun applyPending(accountId: String)
}

internal enum class SyncCycleOutcome { COMPLETE, RETRY, AUTH_REQUIRED }

internal class CloudSyncCycle(private val api: CloudApi, private val store: CloudSyncStore) {
    suspend fun run(
        accountId: String,
        authorization: String,
        stillAllowed: suspend () -> Boolean,
    ): SyncCycleOutcome = try {
        runRequests(accountId, authorization, stillAllowed)
    } catch (_: IOException) {
        SyncCycleOutcome.RETRY
    } catch (_: SerializationException) {
        SyncCycleOutcome.RETRY
    }

    private suspend fun runRequests(
        accountId: String,
        authorization: String,
        stillAllowed: suspend () -> Boolean,
    ): SyncCycleOutcome {
        // A prior write may have committed before its response was lost. Replay that
        // operation before reading the feed so it cannot conflict with its own event.
        send(accountId, authorization, retryOnly = true, stillAllowed)?.let { return it }

        var cursor = store.cursor(accountId)
        repeat(MAX_PAGES) {
            if (!stillAllowed()) return SyncCycleOutcome.COMPLETE
            val reply = api.changes(authorization, cursor)
            if (!reply.isSuccessful) {
                reply.errorBody()?.close()
                return if (reply.code() == 401) SyncCycleOutcome.AUTH_REQUIRED else SyncCycleOutcome.RETRY
            }
            val page = reply.body() ?: return SyncCycleOutcome.RETRY
            if ((page.hasMore || page.changes.isNotEmpty()) &&
                (page.nextCursor == null || page.nextCursor == cursor)
            ) return SyncCycleOutcome.RETRY
            if (!stillAllowed() || !store.storePage(accountId, cursor, page)) {
                return SyncCycleOutcome.COMPLETE
            }
            if (!page.hasMore) {
                // A kit deletion and its child tombstones can straddle pages.
                store.applyPending(accountId)
                return send(accountId, authorization, retryOnly = false, stillAllowed)
                    ?: SyncCycleOutcome.COMPLETE
            }
            cursor = page.nextCursor
        }
        return SyncCycleOutcome.RETRY
    }

    private suspend fun send(
        accountId: String,
        authorization: String,
        retryOnly: Boolean,
        stillAllowed: suspend () -> Boolean,
    ): SyncCycleOutcome? {
        repeat(MAX_WRITES) {
            if (!stillAllowed()) return SyncCycleOutcome.COMPLETE
            val work = store.nextPush(accountId, retryOnly) ?: return null
            if (!stillAllowed()) return SyncCycleOutcome.COMPLETE
            val reply = api.push(authorization, CloudPushBatch(listOf(work.operation)))
            if (reply.isSuccessful) {
                val confirmation = reply.body()?.results?.singleOrNull() ?: return SyncCycleOutcome.RETRY
                if (confirmation.operationId != work.operation.operationId ||
                    confirmation.entity != work.operation.entity ||
                    confirmation.recordId != work.operation.recordId || confirmation.revision <= 0
                ) return SyncCycleOutcome.RETRY
                if (!store.accept(work.lease, confirmation.revision)) return SyncCycleOutcome.RETRY
            } else {
                reply.errorBody()?.close()
                when (reply.code()) {
                    401 -> return SyncCycleOutcome.AUTH_REQUIRED
                    403, 404, 409, 422 -> store.block(work.lease)
                    else -> return SyncCycleOutcome.RETRY
                }
            }
        }
        return SyncCycleOutcome.RETRY
    }

    private companion object {
        const val MAX_PAGES = 4
        const val MAX_WRITES = 16
    }
}
