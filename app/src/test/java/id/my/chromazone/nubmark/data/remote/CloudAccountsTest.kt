package id.my.chromazone.nubmark.data.remote

import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
import id.my.chromazone.nubmark.domain.cloud.CloudAccountState
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudAccountsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun signInAndRestoreRequireConsentAndSignOutClearsItBeforeTheNetworkResult() = runBlocking {
        MockWebServer().use { server ->
            val vault = MemoryVault()
            val accounts = accounts(server, vault)
            server.enqueue(json(tokens("a", "b")))
            server.enqueue(json(account("first")))
            assertNull(accounts.signIn(" fixture@example.invalid ", "synthetic phrase"))
            assertEquals(CloudAccountState.SignedIn("fixture@example.invalid", false), accounts.state.value)
            assertFalse(requireNotNull(vault.saved).uploadAllowed)
            assertNull(accounts.setUploadConsent(true))
            val restarted = accounts(server, vault)
            assertNull(restarted.restore())
            assertEquals(CloudAccountState.SignedIn("fixture@example.invalid", true), restarted.state.value)

            server.enqueue(MockResponse().setResponseCode(503))
            assertEquals(CloudAccountIssue.CONNECTION, restarted.signOut())
            assertNull(vault.saved)
            assertEquals(CloudAccountState.Guest, restarted.state.value)
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun registrationAndAccountSwitchDoNotReuseAnotherAccountsConsent() = runBlocking {
        MockWebServer().use { server ->
            val vault = MemoryVault()
            val accounts = accounts(server, vault)
            server.enqueue(json(account("first"), 201))
            server.enqueue(json(tokens("a", "b")))
            server.enqueue(json(account("first")))
            assertNull(accounts.register("fixture@example.invalid", "synthetic phrase"))
            assertEquals("/api/v1/auth/register", server.takeRequest().path)
            assertNull(accounts.setUploadConsent(true))
            server.enqueue(json(tokens("c", "d")))
            server.enqueue(json(account("other")))
            assertNull(accounts.signIn("fixture@example.invalid", "a second synthetic phrase"))
            assertFalse(requireNotNull(vault.saved).uploadAllowed)
            assertEquals("other", vault.saved?.accountId)
        }
    }

    @Test
    fun expiryRotatesOnceAndAnExplicitRejectionClearsTheSession() = runBlocking {
        MockWebServer().use { server ->
            val vault = MemoryVault(session(server, expiresAt = clock.millis() - 1))
            val accounts = accounts(server, vault)
            server.enqueue(json(tokens("c", "d")))
            assertNull(accounts.refreshExpiredSession())
            assertEquals("d".repeat(43), vault.saved?.refreshToken)
            assertNull(accounts.refreshExpiredSession())
            assertEquals(1, server.requestCount)

            vault.saved = session(server, expiresAt = clock.millis() - 1)
            server.enqueue(MockResponse().setResponseCode(401))
            val restarted = accounts(server, vault)
            assertEquals(CloudAccountIssue.REJECTED, restarted.refreshExpiredSession())
            assertNull(vault.saved)
            assertEquals(CloudAccountState.Guest, restarted.state.value)
        }
    }

    @Test
    fun unavailableAndWrongEndpointDoNotReachTheNetwork() = runBlocking {
        MockWebServer().use { server ->
            val vault = MemoryVault(session(server, expiresAt = clock.millis()))
            val unavailable = CloudAccounts("", null, vault, clock, Dispatchers.Unconfined)
            assertEquals(CloudAccountState.Unavailable, unavailable.state.value)
            assertEquals(CloudAccountIssue.UNAVAILABLE, unavailable.signIn("user@example.invalid", "fixture"))
            val different = CloudAccounts("https://example.invalid/", createCloudApi(server.url("/")), vault, clock, Dispatchers.Unconfined)
            assertNull(different.restore())
            assertEquals(CloudAccountState.Guest, different.state.value)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun aVaultWriteFailureDoesNotEnableConsent() = runBlocking {
        MockWebServer().use { server ->
            val vault = object : MemoryVault(session(server, expiresAt = clock.millis(), consent = false)) {
                override fun save(session: StoredCloudAccount): Unit = throw IOException("fixture")
            }
            val accounts = accounts(server, vault)
            assertEquals(CloudAccountIssue.STORAGE, accounts.setUploadConsent(true))
            assertEquals(CloudAccountState.SignedIn("fixture@example.invalid", false), accounts.state.value)
        }
    }

    @Test
    fun scheduledWorkCannotUseAnAccountWithoutItsOwnConsent() = runBlocking {
        MockWebServer().use { server ->
            val vault = MemoryVault(session(server, expiresAt = clock.millis(), consent = false))
            val accounts = accounts(server, vault)
            assertNull(accounts.uploadAccess("first"))
            assertNull(accounts.setUploadConsent(true))
            assertNull(accounts.uploadAccess("other"))
            assertEquals("Bearer " + "a".repeat(43), accounts.uploadAccess("first")?.authorization)
            assertEquals(
                CloudAccountIssue.REJECTED,
                accounts.refreshExpiredSession(force = true, expectedAccountId = "other"),
            )
            assertEquals(0, server.requestCount)
            assertNull(accounts.setUploadConsent(false))
            assertNull(accounts.uploadAccess("first"))
        }
    }

    @Test
    fun encryptedSessionsUseFreshIvsAndRejectModifiedCiphertext() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val clear = "synthetic test session".encodeToByteArray()
        val first = SessionCipher.encrypt(key, clear)
        val second = SessionCipher.encrypt(key, clear)
        assertNotEquals(first.toList(), second.toList())
        assertArrayEquals(clear, SessionCipher.decrypt(key, first))
        first[first.lastIndex] = (first.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { SessionCipher.decrypt(key, first) }
    }

    private fun accounts(server: MockWebServer, vault: CloudSessionVault): CloudAccounts {
        val endpoint = server.url("/")
        return CloudAccounts(endpoint.toString(), createCloudApi(endpoint), vault, clock, Dispatchers.Unconfined)
    }

    private fun session(server: MockWebServer, expiresAt: Long, consent: Boolean = true) = StoredCloudAccount(
        server.url("/").toString(), "first", "fixture@example.invalid", "a".repeat(43),
        "b".repeat(43), expiresAt, consent,
    )

    private fun tokens(access: String, refresh: String) =
        """{"tokenType":"Bearer","accessToken":"${access.repeat(43)}","refreshToken":"${refresh.repeat(43)}","expiresIn":900}"""

    private fun account(id: String) =
        """{"id":"$id","email":"fixture@example.invalid","createdAt":"2026-12-05T20:00:00Z"}"""

    private fun json(value: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(value)

    private open class MemoryVault(var saved: StoredCloudAccount? = null) : CloudSessionVault {
        override fun load() = saved
        override fun save(session: StoredCloudAccount) { saved = session }
        override fun clear() { saved = null }
    }
}
