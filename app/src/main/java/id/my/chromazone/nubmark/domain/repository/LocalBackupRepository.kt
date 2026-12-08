package id.my.chromazone.nubmark.domain.repository

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

internal data class BackupPreview(
    val id: UUID,
    val exportedAt: Long,
    val kits: Int,
    val photos: Int,
    val journalEntries: Int,
    val completedSessions: Int,
)

internal enum class BackupFailure { INVALID_ARCHIVE, ACTIVE_TIMER, MEDIA_CONFLICT, STORAGE }

internal class BackupException(val failure: BackupFailure, message: String, cause: Throwable? = null) :
    IOException(message, cause)

internal interface LocalBackupRepository {
    suspend fun export(open: () -> OutputStream)
    suspend fun prepare(open: () -> InputStream): BackupPreview
    suspend fun replace(id: UUID)
    suspend fun discard(id: UUID)
    suspend fun recover()
}
