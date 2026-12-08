package id.my.chromazone.nubmark.data.remote

import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
import id.my.chromazone.nubmark.domain.cloud.CloudAccountState
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

internal class CloudAccounts(
    private val endpoint: String,
    private val api: CloudApi?,
    private val vault: CloudSessionVault,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher,
) {
    private val lock = Mutex()
    private var restored = false
    private var session: StoredCloudAccount? = null
    private val mutableState = MutableStateFlow<CloudAccountState>(
        if (api == null) CloudAccountState.Unavailable else CloudAccountState.Guest,
    )
    val state = mutableState.asStateFlow()

    suspend fun restore(): CloudAccountIssue? = lock.withLock {
        handleIssues { restoreIfNeeded() }
    }

    suspend fun signIn(email: String, password: String): CloudAccountIssue? =
        connect(email, password, register = false)

    suspend fun register(email: String, password: String): CloudAccountIssue? =
        connect(email, password, register = true)

    private suspend fun connect(email: String, password: String, register: Boolean): CloudAccountIssue? =
        lock.withLock {
            val service = api ?: return@withLock CloudAccountIssue.UNAVAILABLE
            if (email.isBlank() || password.isEmpty()) return@withLock CloudAccountIssue.INVALID_INPUT
            handleIssues {
                restoreIfNeeded()
                val credentials = Credentials(email.trim(), password)
                if (register) {
                    val registration = service.register(credentials)
                    if (!registration.isSuccessful) return@handleIssues registration.cloudIssue()
                }
                val login = service.login(credentials)
                if (!login.isSuccessful) return@handleIssues login.cloudIssue()
                val tokens = login.body() ?: return@handleIssues CloudAccountIssue.CONNECTION
                val identity = service.account("Bearer ${tokens.accessToken}")
                if (!identity.isSuccessful) return@handleIssues identity.cloudIssue()
                val account = identity.body() ?: return@handleIssues CloudAccountIssue.CONNECTION
                val priorConsent = session?.takeIf { it.accountId == account.id }?.uploadAllowed ?: false
                persist(
                    StoredCloudAccount(
                        endpoint, account.id, account.email, tokens.accessToken, tokens.refreshToken,
                        clock.millis() + tokens.expiresIn * 1000L, priorConsent,
                    ),
                )
                null
            }
        }

    suspend fun setUploadConsent(allowed: Boolean): CloudAccountIssue? = lock.withLock {
        handleIssues {
            restoreIfNeeded()
            val loggedIn = session ?: return@handleIssues CloudAccountIssue.REJECTED
            persist(loggedIn.withConsent(allowed))
            null
        }
    }

    suspend fun signOut(): CloudAccountIssue? = lock.withLock {
        handleIssues {
            restoreIfNeeded()
            val previous = session ?: return@handleIssues null
            useVault { vault.clear() }
            session = null
            publishState()
            val response = api?.logout(RefreshCredential(previous.refreshToken))
            if (response != null && !response.isSuccessful) response.cloudIssue() else null
        }
    }

    suspend fun refreshExpiredSession(
        force: Boolean = false,
        expectedAccountId: String? = null,
    ): CloudAccountIssue? = lock.withLock {
        handleIssues {
            restoreIfNeeded()
            val active = session ?: return@handleIssues CloudAccountIssue.REJECTED
            if (expectedAccountId != null && active.accountId != expectedAccountId) {
                return@handleIssues CloudAccountIssue.REJECTED
            }
            if (!force && active.expiresAtMillis > clock.millis() + 30_000L) return@handleIssues null
            val service = api ?: return@handleIssues CloudAccountIssue.UNAVAILABLE
            val response = service.refresh(RefreshCredential(active.refreshToken))
            if (response.code() == 401) {
                useVault { vault.clear() }
                session = null
                publishState()
            }
            if (!response.isSuccessful) return@handleIssues response.cloudIssue()
            val tokens = response.body() ?: return@handleIssues CloudAccountIssue.CONNECTION
            persist(active.withTokens(tokens, clock.millis()))
            null
        }
    }

    suspend fun accountId(): String? = lock.withLock {
        if (handleIssues { restoreIfNeeded() } != null) return@withLock null
        session?.accountId
    }

    suspend fun uploadAccess(accountId: String): CloudUploadAccess? = lock.withLock {
        if (handleIssues { restoreIfNeeded() } != null) return@withLock null
        val current = session ?: return@withLock null
        val service = api ?: return@withLock null
        if (!current.uploadAllowed || current.accountId != accountId) return@withLock null
        CloudUploadAccess(service, "Bearer ${current.accessToken}")
    }

    private suspend fun restoreIfNeeded(): CloudAccountIssue? {
        if (restored || api == null) return null
        val saved = useVault { vault.load() }
        if (saved?.endpoint == endpoint) session = saved
        restored = true
        publishState()
        return null
    }

    private suspend fun persist(updated: StoredCloudAccount) {
        useVault { vault.save(updated) }
        session = updated
        publishState()
    }

    private fun publishState() {
        mutableState.value = session?.let { CloudAccountState.SignedIn(it.email, it.uploadAllowed) }
            ?: if (api == null) CloudAccountState.Unavailable else CloudAccountState.Guest
    }

    private suspend fun handleIssues(block: suspend () -> CloudAccountIssue?): CloudAccountIssue? =
        try {
            block()
        } catch (_: VaultFailure) {
            CloudAccountIssue.STORAGE
        } catch (_: SerializationException) {
            CloudAccountIssue.CONNECTION
        } catch (_: IOException) {
            CloudAccountIssue.CONNECTION
        }

    private suspend fun <T> useVault(operation: () -> T): T = withContext(dispatcher) {
        try {
            operation()
        } catch (_: GeneralSecurityException) {
            throw VaultFailure()
        } catch (_: IOException) {
            throw VaultFailure()
        } catch (_: IllegalArgumentException) {
            throw VaultFailure()
        }
    }

    private class VaultFailure : RuntimeException()

    private fun retrofit2.Response<*>.cloudIssue(): CloudAccountIssue {
        errorBody()?.close()
        return when (code()) {
            400, 415, 422 -> CloudAccountIssue.INVALID_INPUT
            401 -> CloudAccountIssue.REJECTED
            409 -> CloudAccountIssue.ALREADY_REGISTERED
            429 -> CloudAccountIssue.RATE_LIMITED
            else -> CloudAccountIssue.CONNECTION
        }
    }
}


internal class CloudUploadAccess(val api: CloudApi, val authorization: String)
