package id.my.chromazone.nubmark.data.storage

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.KIT_PHOTO_DIRECTORY
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** The caller holds PhotoFileLock for preservation, the Room commit, and recovery. */
internal class PhotoReplacementJournal(
    filesDir: File,
    private val database: NubmarkDatabase,
    private val io: CoroutineDispatcher,
) {
    private val root = File(filesDir, KIT_PHOTO_DIRECTORY)

    suspend fun preserve(id: UUID, accountId: String, revision: Long, original: File) = withContext(io) {
        if (!original.exists()) return@withContext
        val journal = File(root, "$Prefix$id")
        if (!journal.mkdir()) throw IOException("Could not prepare the photo replacement journal.")
        File(journal, "receipt").outputStream().use { file ->
            file.write("$revision\n$accountId".encodeToByteArray())
            file.fd.sync()
        }
        syncDirectory(journal)
        syncDirectory(root)
        if (!original.renameTo(File(journal, "original"))) throw IOException("Could not preserve the local photo.")
        syncDirectory(journal)
        syncDirectory(root)
    }

    suspend fun flushPublished(id: UUID) = withContext(io) {
        syncDirectory(File(root, id.toString()))
        syncDirectory(root)
    }

    suspend fun recover(): Unit = withContext(io) {
        for (journal in root.listFiles().orEmpty()) {
            if (journal.name.startsWith(RetiredPrefix)) {
                journal.deleteRecursively()
                continue
            }
            if (!journal.name.startsWith(Prefix)) continue
            val id = UUID.fromString(journal.name.removePrefix(Prefix))
            val original = File(journal, "original")
            if (original.exists()) {
                val (revision, accountId) = File(journal, "receipt").readText().split('\n', limit = 2)
                val receipt = database.cloudSyncProgress().remoteRevision(accountId, "kitPhoto", id.toString())
                val destination = File(root, id.toString())
                if (receipt?.revision != revision.toLong() && database.kitPhotos().findById(id) != null) {
                    if (!destination.deleteRecursively() || !original.renameTo(destination)) {
                        throw IOException("Could not recover the local photo.")
                    }
                    syncDirectory(root)
                    syncDirectory(journal)
                }
            }
            // Retire atomically so interrupted cleanup cannot leave a backup without its receipt.
            val retired = File(root, "$RetiredPrefix$id")
            if (!retired.deleteRecursively() || !journal.renameTo(retired)) {
                throw IOException("Could not retire the photo replacement journal.")
            }
            syncDirectory(root)
            retired.deleteRecursively()
        }
    }

    private fun syncDirectory(directory: File) {
        try {
            val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
            try {
                Os.fsync(fd)
            } finally {
                Os.close(fd)
            }
        } catch (cause: ErrnoException) {
            throw IOException("Could not sync the photo directory.", cause)
        }
    }

    private companion object {
        const val Prefix = ".cloud-replace-"
        const val RetiredPrefix = ".cloud-replaced-"
    }
}
