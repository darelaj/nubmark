package id.my.chromazone.nubmark.data.remote

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudApiTest {
    @Test
    fun authExchangesUseTheExpectedRoutesAndKeepSecretsOutOfDebugStrings() = runBlocking {
        MockWebServer().use { server ->
            val api = createCloudApi(server.url("/"))
            val secret = "synthetic passphrase"
            val credentials = Credentials("fixture@example.invalid", secret)
            val token = "a".repeat(43)
            val refresh = "b".repeat(43)
            val pair = """
                {"tokenType":"Bearer","accessToken":"$token","expiresIn":900,"refreshToken":"$refresh"}
            """
            val account = """{"id":"$KIT","email":"fixture@example.invalid","createdAt":"$TIME"}"""
            server.enqueue(json(account, 201))
            server.enqueue(json(pair))
            server.enqueue(json(pair))
            server.enqueue(json(account))
            server.enqueue(MockResponse().setResponseCode(204))

            assertEquals(201, api.register(credentials).code())
            assertEquals("/api/v1/auth/register", server.takeRequest().path)
            val body = requireNotNull(api.login(credentials).body())
            val login = server.takeRequest()
            assertEquals("/api/v1/auth/login", login.path)
            assertNull(login.getHeader("Authorization"))
            assertTrue(login.body.readUtf8().contains(secret))
            assertEquals(900, body.expiresIn)
            assertFalse(credentials.toString().contains(secret))
            assertFalse(body.toString().contains(refresh))
            val refreshRequest = RefreshCredential(refresh)
            assertEquals(token, api.refresh(refreshRequest).body()?.accessToken)
            assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
            assertFalse(refreshRequest.toString().contains(refresh))
            assertEquals("fixture@example.invalid", api.account("Bearer $token").body()?.email)
            assertEquals("Bearer $token", server.takeRequest().getHeader("Authorization"))
            assertEquals(204, api.logout(refreshRequest).code())
            assertEquals("/api/v1/auth/logout", server.takeRequest().path)
        }
    }

    @Test
    fun pullsDecodeAllRecordTypesAndTombstones() = runBlocking {
        MockWebServer().use { server ->
            val api = createCloudApi(server.url("/"))
            val common = """"id":"$LEAF","revision":1,"createdAt":"$TIME","updatedAt":"$TIME""""
            server.enqueue(
                json(
                    """
                    {"nextCursor":"next","hasMore":false,"changes":[
                      {"entity":"kit","record":{$common,"name":"Sample","grade":"HG","status":"BACKLOG"}},
                      {"entity":"buildStage","record":{$common,"kitId":"$KIT","template":"ARMOR","position":1,"state":"DONE"}},
                      {"entity":"buildLogEntry","record":{$common,"kitId":"$KIT","loggedAt":"$TIME","body":"Fitted"}},
                      {"entity":"buildSession","record":{$common,"kitId":"$KIT","startedAt":"$TIME","endedAt":"$TIME","durationMs":120000}},
                      {"entity":"expense","record":{$common,"category":"PAINT","amount":9223372036854775807,"date":"2026-12-05"}},
                      {"entity":"kitPhoto","record":{$common,"kitId":"$KIT","type":"WIP","entryId":"$LEAF"}},
                      {"entity":"kit","id":"$KIT","revision":2,"deletedAt":"$TIME"}
                    ]}
                    """.trimIndent(),
                ),
            )
            val page = requireNotNull(api.changes("Bearer fixture", "opaque", 7).body())
            assertEquals("/api/v1/sync/changes?cursor=opaque&limit=7", server.takeRequest().path)
            assertEquals("next", page.nextCursor)
            assertEquals(7, page.changes.size)
            assertEquals("Sample", (page.changes[0] as CloudChange.Kit).record.name)
            assertEquals(1, (page.changes[1] as CloudChange.Stage).record.position)
            assertEquals("Fitted", (page.changes[2] as CloudChange.Journal).record.body)
            assertEquals(120000L, (page.changes[3] as CloudChange.Session).record.durationMs)
            assertEquals(Long.MAX_VALUE, (page.changes[4] as CloudChange.Expense).record.amount)
            assertEquals(LEAF, (page.changes[5] as CloudChange.Photo).record.entryId)
            assertEquals(2L, (page.changes[6] as CloudChange.Tombstone).revision)
        }
    }

    @Test
    fun pushesPreserveExplicitNullsAndReadAReplayAcknowledgment() = runBlocking {
        MockWebServer().use { server ->
            val api = createCloudApi(server.url("/"))
            val operation = CloudOperation(
                operationId = LEAF,
                entity = CloudEntity.KIT,
                recordId = KIT,
                action = CloudAction.UPDATE,
                expectedRevision = 1,
                values = buildJsonObject { put("coverPhotoId", JsonNull) },
            )
            server.enqueue(
                json(
                    """{"results":[{"operationId":"$LEAF","entity":"kit","recordId":"$KIT","revision":2,"outcome":"replayed"}]}""",
                ),
            )
            val response = api.push("Bearer fixture", CloudPushBatch(listOf(operation)))
            val request = server.takeRequest()
            assertEquals("/api/v1/sync/push", request.path)
            assertTrue(request.body.readUtf8().contains(""""coverPhotoId":null"""))
            assertEquals(CloudOutcome.REPLAYED, response.body()?.results?.single()?.outcome)
        }
    }

    @Test
    fun privatePhotoOperationsAttachAuthAndStreamTheResponse() = runBlocking {
        MockWebServer().use { server ->
            val api = createCloudApi(server.url("/"))
            val bytes = byteArrayOf(1, 2, 3)
            val jpeg = "image/jpeg".toMediaType()
            val photo = """
                {"id":"$LEAF","kitId":"$KIT","type":"WIP","revision":1,"createdAt":"$TIME","updatedAt":"$TIME"}
            """
            server.enqueue(json(photo, 201))
            server.enqueue(MockResponse().setBody(okio.Buffer().write(bytes)))
            server.enqueue(MockResponse().setResponseCode(204))

            val metadata = api.uploadPhoto(
                "Bearer fixture", KIT, LEAF.toRequestBody(), "WIP".toRequestBody(), null,
                MultipartBody.Part.createFormData("image", "fixture.jpg", bytes.toRequestBody(jpeg)),
            )
            assertEquals(LEAF, metadata.body()?.id)
            val upload = server.takeRequest()
            assertEquals("/api/v1/kits/$KIT/photos", upload.path)
            assertTrue(upload.body.readUtf8().contains("""name="image""""))
            api.downloadPhoto("Bearer fixture", KIT, LEAF, "thumbnail").body()?.use {
                assertArrayEquals(bytes, it.bytes())
            } ?: error("Missing photo body")
            assertEquals("/api/v1/kits/$KIT/photos/$LEAF?variant=thumbnail", server.takeRequest().path)
            assertEquals(204, api.deletePhoto("Bearer fixture", KIT, LEAF, "\"1\"").code())
            assertEquals("\"1\"", server.takeRequest().getHeader("If-Match"))
        }
    }

    @Test
    fun rejectsCleartextToRemoteHostsAndDoesNotFollowRedirects() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            createCloudApi("http://example.invalid/".toHttpUrl())
        }
        MockWebServer().use { server ->
            val api = createCloudApi(server.url("/"))
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", "/other"))
            assertEquals(307, api.refresh(RefreshCredential("fixture")).code())
            assertEquals(1, server.requestCount)

            server.enqueue(json(
                """{"code":"CONFLICT","message":"Conflict","requestId":"fixture"}""", 409,
            ))
            val conflict = api.push("Bearer fixture", CloudPushBatch(emptyList()))
            assertEquals(409, conflict.code())
            val problem = requireNotNull(conflict.errorBody()).use {
                cloudJson.decodeFromString<CloudError>(it.string())
            }
            assertEquals("CONFLICT", problem.code)
            assertEquals("fixture", problem.requestId)
        }
    }

    private fun json(body: String, status: Int = 200): MockResponse =
        MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private companion object {
        const val KIT = "71b360c0-9a93-4bc1-9163-2267c0d80d92"
        const val LEAF = "dd482add-638e-4017-9586-ead89c2b2cca"
        const val TIME = "2026-12-05T20:00:00Z"
    }
}
