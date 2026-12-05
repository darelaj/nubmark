package id.my.chromazone.nubmark.data.backup

import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.BackupException
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupArchiveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val archive = BackupArchive()
    private val kit = KitEntity(UUID(0, 1), "Local kit", KitGrade.HG, status = KitStatus.BACKLOG, createdAt = 0, updatedAt = 0)

    @Test
    fun roundTripWithoutPhotosUsesTheVersionedManifest() {
        val exportedAt = 125_000L
        val backup = archive.read(export().inputStream(), folder.newFolder())
        assertEquals(exportedAt, backup.exportedAt)
        assertEquals(listOf(kit), backup.snapshot.kits)
        assertTrue(backup.photoDigests.isEmpty())
    }

    @Test
    fun anEditedRecordFileFailsChecksumVerification() {
        val files = readZip(export()).toMutableMap()
        val records = checkNotNull(files["records.json"]).decodeToString()
        files["records.json"] = records.replace("Local kit", "Altered kit").encodeToByteArray()

        val stage = folder.newFolder()
        assertInvalid(writeZip(files), stage)
    }

    @Test
    fun unexpectedArchivePathsAreRejectedBeforeStagingFiles() {
        val stage = folder.newFolder("staging")
        assertInvalid(writeZip(mapOf("../outside.txt" to "untrusted".encodeToByteArray())), stage)
        assertFalse(File(folder.root, "outside.txt").exists())
        assertTrue(stage.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aCrossKitCoverReferenceFailsRecordValidation() {
        val first = BackupKit(kit.id.toString(), "First", "HG", status = "BACKLOG", createdAt = 0, updatedAt = 0)
        val second = first.copy(id = UUID(0, 2).toString(), name = "Second")
        val photo = BackupPhoto(UUID(0, 3).toString(), second.id, "BOX", createdAt = 0, updatedAt = 0)
        val data = BackupRecords(
            listOf(first.copy(coverPhotoId = photo.id), second), emptyList(), emptyList(), emptyList(), emptyList(), listOf(photo),
        )

        assertTrue(runCatching(data::toSnapshot).exceptionOrNull() is IllegalArgumentException)
    }

    private fun assertInvalid(zip: ByteArray, stage: File) {
        val failure = runCatching { archive.read(zip.inputStream(), stage) }.exceptionOrNull() as BackupException
        assertEquals(BackupFailure.INVALID_ARCHIVE, failure.failure)
    }

    private fun export(): ByteArray {
        val data = BackupSnapshot(listOf(kit), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val out = ByteArrayOutputStream()
        archive.write(data, folder.newFolder(), 125_000L, out)
        return out.toByteArray()
    }

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                put(entry.name, zip.readBytes())
                zip.closeEntry()
            }
        }
    }

    private fun writeZip(data: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            data.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
