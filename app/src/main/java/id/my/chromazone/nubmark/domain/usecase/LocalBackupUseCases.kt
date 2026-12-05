package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.repository.BackupException
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import id.my.chromazone.nubmark.domain.repository.LocalBackupRepository
import id.my.chromazone.nubmark.timer.BuildTimer
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

internal class LocalBackupUseCases(
    private val repository: LocalBackupRepository,
    private val timer: BuildTimer,
) {
    suspend fun export(open: () -> OutputStream) = repository.export(open)

    suspend fun prepare(open: () -> InputStream) = repository.prepare(open)

    suspend fun replace(id: UUID) {
        if (!timer.runWhileIdle { repository.replace(id) }) {
            throw BackupException(BackupFailure.ACTIVE_TIMER, "Finish the timer before restoring.")
        }
    }

    suspend fun discard(id: UUID) = repository.discard(id)

    suspend fun recover() = repository.recover()
}
