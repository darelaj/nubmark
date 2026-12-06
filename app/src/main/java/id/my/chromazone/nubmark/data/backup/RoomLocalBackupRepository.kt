package id.my.chromazone.nubmark.data.backup

import android.util.AtomicFile
import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.storage.PhotoFileLock
import id.my.chromazone.nubmark.data.storage.PhotoReplacementJournal
import id.my.chromazone.nubmark.data.storage.PrivatePhotoStore
import id.my.chromazone.nubmark.domain.model.KIT_PHOTO_DIRECTORY
import id.my.chromazone.nubmark.domain.repository.BackupException
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import id.my.chromazone.nubmark.domain.repository.BackupPreview
import id.my.chromazone.nubmark.domain.repository.LocalBackupRepository
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class RoomLocalBackupRepository(
    private val database: NubmarkDatabase,
    private val filesDir: File,
    private val cacheDir: File,
    noBackupDir: File,
    private val fileLock: PhotoFileLock,
    private val dispatcher: CoroutineDispatcher,
    private val clock: Clock,
    private val archive: BackupArchive = BackupArchive(),
) : LocalBackupRepository {
    private val dao = database.backup()
    private val operations = Mutex()
    private val prepared = mutableMapOf<UUID, ValidatedBackup>()
    private val photoStore = PrivatePhotoStore(filesDir, dispatcher)
    private val photoReplacement = PhotoReplacementJournal(filesDir, database, dispatcher)
    private val journal = AtomicFile(File(noBackupDir, "nubmark-restore.pending"))

    override suspend fun export(open: () -> OutputStream): Unit = withContext(dispatcher) {
        val temporary = File.createTempFile("nubmark-export-", ".zip", cacheDir)
        try {
            fileLock.mutex.withLock {
                recoverLocked()
                val snapshot = database.withTransaction {
                    BackupSnapshot(dao.kits(), dao.stages(), dao.journal(), dao.sessions(), dao.expenses(), dao.photos())
                }
                temporary.outputStream().use { archive.write(snapshot, filesDir, clock.millis(), it) }
            }
            temporary.inputStream().use { input -> open().use { output -> input.copyTo(output) } }
        } finally {
            temporary.delete()
        }
    }

    override suspend fun prepare(open: () -> InputStream): BackupPreview = withContext(dispatcher) {
        operations.withLock {
            val id = UUID.randomUUID()
            val stage = stageDirectory(id)
            ensureDirectory(stage)
            try {
                val backup = open().use { archive.read(it, stage) }
                prepared[id] = backup
                val snapshot = backup.snapshot
                BackupPreview(
                    id, backup.exportedAt, snapshot.kits.size, snapshot.photos.size,
                    snapshot.journal.size, snapshot.sessions.size,
                )
            } finally {
                if (id !in prepared) stage.deleteRecursively()
            }
        }
    }

    override suspend fun replace(id: UUID): Unit = withContext(dispatcher) {
        operations.withLock {
            fileLock.mutex.withLock {
                recoverLocked()
                val backup = prepared.remove(id) ?: throw BackupException(
                    BackupFailure.INVALID_ARCHIVE, "Select the backup file again.",
                )
                try {
                    checkExistingPhotos(backup)
                    writeJournal(id)
                    publishNewPhotos(backup)
                    database.withTransaction {
                        val data = backup.snapshot
                        // Kit children cascade. Clear expenses first because their kit link uses SET NULL.
                        dao.clearExpenses()
                        dao.clearKits()
                        dao.insertKits(data.kits)
                        dao.insertStages(data.stages)
                        dao.insertJournal(data.journal)
                        dao.insertSessions(data.sessions)
                        dao.insertExpenses(data.expenses)
                        dao.insertPhotos(data.photos)
                    }
                } finally {
                    withContext(NonCancellable) {
                        recoverLocked()
                        backup.stage.deleteRecursively()
                    }
                }
            }
        }
    }

    override suspend fun discard(id: UUID): Unit = withContext(dispatcher) {
        operations.withLock { prepared.remove(id)?.stage?.deleteRecursively() }
    }

    override suspend fun recover(): Unit = withContext(dispatcher) {
        operations.withLock { fileLock.mutex.withLock { recoverLocked() } }
    }

    private suspend fun checkExistingPhotos(backup: ValidatedBackup) {
        val referenced = database.kitPhotos().allIds().toSet()
        backup.snapshot.photos.forEach { photo ->
            val folder = File(filesDir, "$KIT_PHOTO_DIRECTORY/${photo.id}")
            if (folder.exists() || photo.id in referenced) {
                val known = listOf(false to photo.relativePath, true to photo.thumbnailPath).all { (thumbnail, relative) ->
                    val original = File(filesDir, relative)
                    val name = backupPhotoName(photo.id, thumbnail)
                    original.isFile && fileDigest(name, original) == backup.photoDigests[name]
                }
                if (!known) throw BackupException(BackupFailure.MEDIA_CONFLICT, "The same photo ID has different image data.")
            }
        }
    }

    private fun publishNewPhotos(backup: ValidatedBackup) {
        val root = File(filesDir, KIT_PHOTO_DIRECTORY)
        ensureDirectory(root)
        backup.snapshot.photos.forEach { photo ->
            val target = File(root, photo.id.toString())
            if (!target.exists()) {
                val staged = File(backup.stage, "photos/${photo.id}")
                if (!staged.renameTo(target)) throw IOException("Could not install a restored photo.")
            }
        }
    }

    private suspend fun recoverLocked() {
        photoReplacement.recover()
        if (!journal.baseFile.exists()) return
        // Photo IDs are immutable. Before the Room commit, newly published files are orphans.
        // After it, the rows protect them and any superseded files can be removed.
        val id = canonicalUuid(journal.readFully().decodeToString())
        photoStore.cleanOrphans(database.kitPhotos().allIds().toSet())
        stageDirectory(id).deleteRecursively()
        journal.delete()
    }

    private fun writeJournal(id: UUID) {
        val file = journal.startWrite()
        try {
            file.write(id.toString().encodeToByteArray())
            journal.finishWrite(file)
        } catch (exception: Throwable) {
            journal.failWrite(file)
            throw exception
        }
    }

    private fun stageDirectory(id: UUID): File = File(cacheDir, "nubmark-restore-$id")
}
