package id.my.chromazone.nubmark.data.sync

internal interface CloudWorkScheduler {
    suspend fun enable(accountId: String)
    suspend fun disable(accountId: String)
}
