package id.my.chromazone.nubmark.data.remote

import kotlinx.serialization.Serializable

@Serializable
internal class StoredCloudAccount(
    val endpoint: String,
    val accountId: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val uploadAllowed: Boolean = false,
) {
    fun withConsent(allowed: Boolean) = StoredCloudAccount(
        endpoint, accountId, email, accessToken, refreshToken, expiresAtMillis, allowed,
    )

    fun withTokens(tokens: CloudTokenPair, nowMillis: Long) = StoredCloudAccount(
        endpoint, accountId, email, tokens.accessToken, tokens.refreshToken,
        nowMillis + tokens.expiresIn * 1000L, uploadAllowed,
    )
}

internal interface CloudSessionVault {
    fun load(): StoredCloudAccount?
    fun save(session: StoredCloudAccount)
    fun clear()
}
