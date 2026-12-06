package id.my.chromazone.nubmark.data.sync

import id.my.chromazone.nubmark.data.local.SyncPushLease
import id.my.chromazone.nubmark.data.remote.CloudAction
import id.my.chromazone.nubmark.data.remote.CloudChangePage
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudOperation
import id.my.chromazone.nubmark.data.remote.createCloudApi
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncCycleTest {
    @Test
    fun replaysCommittedWorkBeforePullingAndThenSendsNewEdits() = runBlocking {
        MockWebServer().use { server ->
            val store = FixtureStore(
                old = operation(OLD),
                new = operation(NEW),
            )
            server.enqueue(json(acknowledgment(OLD, "replayed"), 200))
            server.enqueue(json("""{"changes":[],"nextCursor":null,"hasMore":false}""", 200))
            server.enqueue(json(acknowledgment(NEW, "applied"), 200))
            val cycle = CloudSyncCycle(createCloudApi(server.url("/")), store)
            assertEquals(SyncCycleOutcome.COMPLETE, cycle.run("fixture", "Bearer synthetic") { true })
            val first = server.takeRequest()
            assertEquals("/api/v1/sync/push", first.path)
            assertTrue(first.body.readUtf8().contains(OLD))
            assertEquals("/api/v1/sync/changes", server.takeRequest().path)
            val submitted = server.takeRequest()
            assertEquals("/api/v1/sync/push", submitted.path)
            assertTrue(submitted.body.readUtf8().contains(NEW))
            assertEquals(listOf(OLD, NEW), store.accepted)
            assertEquals(1, store.pages)
        }
    }

    @Test
    fun respectsConsentAndKeepsInflightOperationsWhenTheBackendIsDown() = runBlocking {
        MockWebServer().use { server ->
            val store = FixtureStore(old = operation(OLD))
            val cycle = CloudSyncCycle(createCloudApi(server.url("/")), store)
            assertEquals(SyncCycleOutcome.COMPLETE, cycle.run("fixture", "Bearer synthetic") { false })
            assertEquals(0, server.requestCount)
            server.enqueue(json("{}", 503))
            assertEquals(SyncCycleOutcome.RETRY, cycle.run("fixture", "Bearer synthetic") { true })
            assertEquals(OLD, store.old?.operation?.operationId)
            assertTrue(store.accepted.isEmpty())
            server.enqueue(json("{}", 401))
            assertEquals(SyncCycleOutcome.AUTH_REQUIRED, cycle.run("fixture", "Bearer synthetic") { true })
        }
    }

    @Test
    fun retainsConflictingOperationsAndStopsOnNonAdvancingPages() = runBlocking {
        MockWebServer().use { server ->
            val store = FixtureStore(old = operation(OLD))
            val cycle = CloudSyncCycle(createCloudApi(server.url("/")), store)
            server.enqueue(json("{}", 409))
            server.enqueue(json("""{"changes":[],"nextCursor":null,"hasMore":true}""", 200))
            assertEquals(SyncCycleOutcome.RETRY, cycle.run("fixture", "Bearer synthetic") { true })
            assertEquals(listOf(OLD), store.blocked)
            assertTrue(store.accepted.isEmpty())
            assertEquals(0, store.pages)
        }
    }

    @Test
    fun holdsIncompletePageSequencesUntilTheirFinalPageArrives() = runBlocking {
        MockWebServer().use { server ->
            val store = FixtureStore()
            val cycle = CloudSyncCycle(createCloudApi(server.url("/")), store)
            server.enqueue(json("""{"changes":[],"nextCursor":"more","hasMore":true}""", 200))
            server.enqueue(json("{}", 503))
            assertEquals(SyncCycleOutcome.RETRY, cycle.run("fixture", "Bearer synthetic") { true })
            assertEquals(1, store.pages)
            assertEquals(emptyList<Int>(), store.appliedAfterPages)

            server.enqueue(json("""{"changes":[],"nextCursor":"done","hasMore":false}""", 200))
            assertEquals(SyncCycleOutcome.COMPLETE, cycle.run("fixture", "Bearer synthetic") { true })
            assertEquals(listOf(2), store.appliedAfterPages)
            server.takeRequest()
            assertEquals("/api/v1/sync/changes?cursor=more", server.takeRequest().path)
            assertEquals("/api/v1/sync/changes?cursor=more", server.takeRequest().path)
        }
    }

    private fun operation(id: String): PreparedCloudPush {
        val op = CloudOperation(
            operationId = id, entity = CloudEntity.KIT, recordId = KIT, action = CloudAction.CREATE,
            values = buildJsonObject {
                put("name", "Sample")
                put("grade", "HG")
                put("status", "BACKLOG")
            },
        )
        return PreparedCloudPush(SyncPushLease("fixture", "kit", KIT, id, 1, false, "{}"), op)
    }

    private fun acknowledgment(id: String, outcome: String) =
        """{"results":[{"operationId":"$id","entity":"kit","recordId":"$KIT","revision":1,"outcome":"$outcome"}]}"""

    private fun json(body: String, status: Int) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody(body)

    private class FixtureStore(
        var old: PreparedCloudPush? = null,
        var new: PreparedCloudPush? = null,
    ) : CloudSyncStore {
        val accepted = mutableListOf<String>()
        val blocked = mutableListOf<String>()
        var pages = 0
        val appliedAfterPages = mutableListOf<Int>()
        private var savedCursor: String? = null

        override suspend fun nextPush(accountId: String, retryOnly: Boolean) =
            old ?: new.takeUnless { retryOnly }

        override suspend fun accept(lease: SyncPushLease, revision: Long): Boolean {
            accepted += lease.operationId
            if (old?.lease == lease) old = null
            if (new?.lease == lease) new = null
            return true
        }

        override suspend fun block(lease: SyncPushLease) {
            blocked += lease.operationId
            if (old?.lease == lease) old = null
            if (new?.lease == lease) new = null
        }

        override suspend fun cursor(accountId: String): String? = savedCursor

        override suspend fun storePage(accountId: String, cursor: String?, page: CloudChangePage): Boolean {
            pages++
            savedCursor = page.nextCursor
            return true
        }

        override suspend fun applyPending(accountId: String) {
            appliedAfterPages += pages
        }
    }

    private companion object {
        const val KIT = "71b360c0-9a93-4bc1-9163-2267c0d80d92"
        const val OLD = "dd482add-638e-4017-9586-ead89c2b2cca"
        const val NEW = "005577aa-2134-4356-8968-010101010101"
    }
}
