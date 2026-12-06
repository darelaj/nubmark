package id.my.chromazone.nubmark.data.remote

import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

class CloudBackendContractTest {
    @Test
    fun twoClientsCanExchangeCommittedCollectionChanges() = runBlocking {
        val endpoint = System.getenv("NUBMARK_TEST_BACKEND_URL")
        assumeTrue("Requires the disposable Nubmark loopback backend", !endpoint.isNullOrBlank())
        val baseUrl = requireNotNull(endpoint).toHttpUrl()
        require(baseUrl.scheme == "http" && baseUrl.host == "127.0.0.1")
        val writer = createCloudApi(baseUrl)
        val reader = createCloudApi(baseUrl)
        val credentials = Credentials("fixture-${UUID.randomUUID()}@example.com", "synthetic fixture password")
        assertEquals(201, writer.register(credentials).code())
        val writerPair = requireNotNull(writer.login(credentials).body())
        val readerPair = requireNotNull(reader.login(credentials).body())
        val writerAuth = "Bearer ${writerPair.accessToken}"
        val readerAuth = "Bearer ${readerPair.accessToken}"
        val owner = requireNotNull(writer.account(writerAuth).body())
        assertEquals(owner.id, reader.account(readerAuth).body()?.id)
        val empty = requireNotNull(reader.changes(readerAuth).body())
        assertEquals(emptyList<CloudChange>(), empty.changes)
        assertNull(empty.nextCursor)

        val kit = UUID.randomUUID().toString()
        val create = CloudOperation(
            operationId = UUID.randomUUID().toString(), entity = CloudEntity.KIT,
            recordId = kit, action = CloudAction.CREATE,
            values = buildJsonObject {
                put("name", "Synthetic kit")
                put("grade", "HG")
                put("status", "BACKLOG")
            },
        )
        val original = CloudPushBatch(listOf(create))
        assertEquals(CloudOutcome.APPLIED, writer.push(writerAuth, original).body()?.results?.single()?.outcome)
        assertEquals(CloudOutcome.REPLAYED, writer.push(writerAuth, original).body()?.results?.single()?.outcome)
        val page = requireNotNull(reader.changes(readerAuth, limit = 1).body())
        assertEquals(kit, (page.changes.single() as CloudChange.Kit).record.id)
        assertNotNull(page.nextCursor)

        val delete = create.copy(
            operationId = UUID.randomUUID().toString(), action = CloudAction.DELETE,
            expectedRevision = 1, values = null,
        )
        assertEquals(2L, writer.push(writerAuth, CloudPushBatch(listOf(delete))).body()?.results?.single()?.revision)
        val deletion = requireNotNull(reader.changes(readerAuth, page.nextCursor).body())
        assertEquals(kit, (deletion.changes.single() as CloudChange.Tombstone).id)
        val renewed = requireNotNull(writer.refresh(RefreshCredential(writerPair.refreshToken)).body())
        assertEquals(401, writer.account(writerAuth).code())
        assertEquals(owner.id, writer.account("Bearer ${renewed.accessToken}").body()?.id)
        assertEquals(204, writer.logout(RefreshCredential(renewed.refreshToken)).code())
        assertEquals(owner.id, reader.account(readerAuth).body()?.id)
        assertEquals(204, reader.logout(RefreshCredential(readerPair.refreshToken)).code())
    }
}
