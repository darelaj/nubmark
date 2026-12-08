package id.my.chromazone.nubmark.data.backup

import android.graphics.BitmapFactory
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import id.my.chromazone.nubmark.domain.repository.BackupException
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val FORMAT_VERSION = 1
private const val MANIFEST_NAME = "manifest.json"
private const val RECORDS_NAME = "records.json"
private const val MAX_ENTRIES = 10_002
private const val MAX_ARCHIVE_BYTES = 1_073_741_824L
private const val MAX_MANIFEST_BYTES = 4_194_304L
private const val MAX_RECORDS_BYTES = 16_777_216L
private const val MAX_PHOTO_BYTES = 8_388_608L
private val photoEntryName = Regex("""photos/([0-9a-f-]{36})/(image|thumbnail)\.jpg""")
private val checksumPattern = Regex("[0-9a-f]{64}")

@Serializable
internal data class BackupDigest(val name: String, val sha256: String, val size: Long)

@Serializable
internal data class BackupManifest(val schemaVersion: Int, val exportedAt: Long, val entries: List<BackupDigest>)

internal data class ValidatedBackup(
    val snapshot: BackupSnapshot,
    val exportedAt: Long,
    val stage: File,
    val photoDigests: Map<String, BackupDigest>,
)

internal class BackupArchive {
    fun write(snapshot: BackupSnapshot, filesDir: File, exportedAt: Long, output: OutputStream) {
        require(snapshot.photos.size * 2 + 2 <= MAX_ENTRIES)
        val records = Json.encodeToString(snapshot.toArchive()).encodeToByteArray()
        val entries = mutableListOf<BackupDigest>()
        var remaining = MAX_ARCHIVE_BYTES

        ZipOutputStream(output.buffered()).use { zip ->
            fun record(name: String, input: InputStream, limit: Long) {
                val digest = zip.writeEntry(name, input, minOf(limit, remaining), exportedAt)
                entries.add(digest)
                remaining -= digest.size
            }
            record(RECORDS_NAME, ByteArrayInputStream(records), MAX_RECORDS_BYTES)
            snapshot.photos.forEach { photo ->
                listOf(false to photo.relativePath, true to photo.thumbnailPath).forEach { (thumbnail, relativePath) ->
                    require(relativePath == kitPhotoPath(photo.id, thumbnail))
                    val source = File(filesDir, relativePath)
                    source.inputStream().use { record(backupPhotoName(photo.id, thumbnail), it, MAX_PHOTO_BYTES) }
                }
            }
            val manifest = Json.encodeToString(BackupManifest(FORMAT_VERSION, exportedAt, entries)).encodeToByteArray()
            zip.writeEntry(MANIFEST_NAME, ByteArrayInputStream(manifest), minOf(MAX_MANIFEST_BYTES, remaining), exportedAt)
        }
    }

    fun read(input: InputStream, stage: File): ValidatedBackup = try {
        val entries = extract(input, stage)
        val manifest = Json.decodeFromString<BackupManifest>(File(stage, MANIFEST_NAME).readText())
        require(manifest.schemaVersion == FORMAT_VERSION)
        require(manifest.entries.all { checksumPattern.matches(it.sha256) })
        val expected = manifest.entries.associateBy(BackupDigest::name)
        require(expected.size == manifest.entries.size && expected == entries - MANIFEST_NAME)

        val records = Json.decodeFromString<BackupRecords>(File(stage, RECORDS_NAME).readText())
        val snapshot = records.toSnapshot()
        val photos = snapshot.photos.flatMap { photo -> listOf(backupPhotoName(photo.id, false), backupPhotoName(photo.id, true)) }
        require(expected.keys == photos.toSet() + RECORDS_NAME)
        photos.forEach { name -> verifyImage(File(stage, name), thumbnail = name.endsWith("/thumbnail.jpg")) }
        ValidatedBackup(snapshot, manifest.exportedAt, stage, expected - RECORDS_NAME)
    } catch (exception: IllegalArgumentException) {
        throw invalid(exception)
    } catch (exception: ZipException) {
        throw invalid(exception)
    } catch (exception: EOFException) {
        throw invalid(exception)
    }

    private fun extract(input: InputStream, stage: File): Map<String, BackupDigest> {
        val entries = mutableMapOf<String, BackupDigest>()
        var extractedBytes = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                require(!entry.isDirectory && entries.size < MAX_ENTRIES && name !in entries)
                val limit = when (name) {
                    MANIFEST_NAME -> MAX_MANIFEST_BYTES
                    RECORDS_NAME -> MAX_RECORDS_BYTES
                    else -> {
                        val match = requireNotNull(photoEntryName.matchEntire(name))
                        canonicalUuid(match.groupValues[1])
                        MAX_PHOTO_BYTES
                    }
                }
                val target = File(stage, name)
                ensureDirectory(checkNotNull(target.parentFile))
                val digest = FileOutputStream(target).use { output ->
                    val result = copyDigest(name, zip, output, minOf(limit, MAX_ARCHIVE_BYTES - extractedBytes))
                    output.fd.sync()
                    result
                }
                extractedBytes += digest.size
                entries[name] = digest
                zip.closeEntry()
            }
        }
        require(MANIFEST_NAME in entries && RECORDS_NAME in entries)
        return entries
    }

    private fun verifyImage(file: File, thumbnail: Boolean) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val limit = if (thumbnail) 400 else 1_600
        require(bounds.outMimeType == "image/jpeg" && bounds.outWidth in 1..limit && bounds.outHeight in 1..limit)
    }

    private fun invalid(cause: Throwable): BackupException =
        BackupException(BackupFailure.INVALID_ARCHIVE, "The archive could not be validated.", cause)
}

internal fun backupPhotoName(id: UUID, thumbnail: Boolean): String =
    "photos/$id/" + if (thumbnail) "thumbnail.jpg" else "image.jpg"

internal fun ensureDirectory(directory: File) {
    if (!directory.isDirectory && !directory.mkdirs()) throw java.io.IOException("Could not create a backup directory.")
}

internal fun fileDigest(name: String, file: File): BackupDigest =
    file.inputStream().buffered().use { copyDigest(name, it, null, MAX_PHOTO_BYTES) }

private fun ZipOutputStream.writeEntry(name: String, input: InputStream, limit: Long, time: Long): BackupDigest {
    putNextEntry(ZipEntry(name).apply { setTime(time) })
    val digest = copyDigest(name, input, this, limit)
    closeEntry()
    return digest
}

private fun copyDigest(name: String, input: InputStream, output: OutputStream?, limit: Long): BackupDigest {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var size = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        size += count
        require(size <= limit)
        digest.update(buffer, 0, count)
        output?.write(buffer, 0, count)
    }
    val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return BackupDigest(name, hash, size)
}
