package id.my.chromazone.nubmark.data.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import id.my.chromazone.nubmark.domain.model.KIT_PHOTO_DIRECTORY
import id.my.chromazone.nubmark.domain.repository.PhotoSource
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val FULL_EDGE = 1600
private const val THUMBNAIL_EDGE = 400
private const val PENDING_PREFIX = ".import-"

internal class PrivatePhotoStore(filesDir: File, private val dispatcher: CoroutineDispatcher) {
    private val root = File(filesDir, KIT_PHOTO_DIRECTORY)

    suspend fun write(id: UUID, source: PhotoSource): Unit = withContext(dispatcher) {
        val pending = File(root, "$PENDING_PREFIX$id")
        val destination = File(root, id.toString())
        if (!pending.mkdirs()) throw IOException("Could not create the photo staging directory.")

        val bitmaps = mutableSetOf<Bitmap>()
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            source.open().use { BitmapFactory.decodeStream(it, null, bounds) }
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("The image could not be read.")

            val options = BitmapFactory.Options().apply {
                inSampleSize = Integer.highestOneBit((longest / FULL_EDGE).coerceAtLeast(1))
            }
            val decoded = source.open().use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw IOException("The image could not be decoded.")
            bitmaps.add(decoded)
            val orientation = try {
                source.open().use { ExifInterface(it) }.let { it.isFlipped to it.rotationDegrees }
            } catch (_: IOException) {
                false to 0
            }
            val (flip, rotation) = orientation
            val oriented = if (flip || rotation != 0) {
                val matrix = Matrix().apply {
                    if (flip) postScale(-1f, 1f)
                    postRotate(rotation.toFloat())
                }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                    .also(bitmaps::add)
            } else {
                decoded
            }
            val scaled = oriented.limitEdge(FULL_EDGE).also(bitmaps::add)
            val full = if (scaled.hasAlpha()) {
                Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888).also { background ->
                    bitmaps.add(background)
                    Canvas(background).apply {
                        drawColor(Color.WHITE)
                        drawBitmap(scaled, 0f, 0f, null)
                    }
                }
            } else {
                scaled
            }
            val thumbnail = full.limitEdge(THUMBNAIL_EDGE).also(bitmaps::add)
            full.writeJpeg(File(pending, "image.jpg"), quality = 88)
            thumbnail.writeJpeg(File(pending, "thumbnail.jpg"), quality = 82)
            if (!pending.renameTo(destination)) throw IOException("Could not publish the imported image.")
        } finally {
            bitmaps.forEach(Bitmap::recycle)
            pending.deleteRecursively()
        }
    }

    fun imageFile(id: UUID): File = File(File(root, id.toString()), "image.jpg")

    suspend fun hasFiles(id: UUID): Boolean = withContext(dispatcher) {
        val directory = File(root, id.toString())
        File(directory, "image.jpg").isFile && File(directory, "thumbnail.jpg").isFile
    }

    suspend fun publishVerified(
        id: UUID,
        image: File,
        thumbnail: File,
        beforePublish: suspend (File) -> Unit = {},
    ): Unit = withContext(dispatcher) {
        val pending = File(root, "$PENDING_PREFIX$id")
        val destination = File(root, id.toString())
        if (!pending.deleteRecursively() || !pending.mkdirs()) {
            throw IOException("Could not stage the downloaded photo.")
        }
        try {
            stageNormalizedJpeg(image, File(pending, "image.jpg"), FULL_EDGE)
            stageNormalizedJpeg(thumbnail, File(pending, "thumbnail.jpg"), THUMBNAIL_EDGE)
            beforePublish(destination)
            if (!destination.deleteRecursively() || !pending.renameTo(destination)) {
                throw IOException("Could not publish the downloaded photo.")
            }
        } finally {
            pending.deleteRecursively()
        }
    }

    suspend fun remove(id: UUID) {
        withContext(dispatcher) { File(root, id.toString()).deleteRecursively() }
    }

    suspend fun cleanOrphans(retained: Set<UUID>) = withContext(dispatcher) {
        val retainedNames = retained.mapTo(hashSetOf(), UUID::toString)
        root.listFiles().orEmpty().forEach { directory ->
            val name = directory.name
            val photoId = runCatching { UUID.fromString(name.removePrefix(PENDING_PREFIX)) }.getOrNull()
            if (photoId != null && name !in retainedNames) directory.deleteRecursively()
        }
    }
}

private fun Bitmap.limitEdge(maxEdge: Int): Bitmap {
    val longest = maxOf(width, height)
    if (longest <= maxEdge) return this

    val scale = maxEdge.toFloat() / longest
    val scaledWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val scaledHeight = (height * scale).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(this, scaledWidth, scaledHeight, true)
}

private fun Bitmap.writeJpeg(file: File, quality: Int) {
    file.outputStream().use { output ->
        if (!compress(Bitmap.CompressFormat.JPEG, quality, output)) throw IOException("Could not encode the photo.")
        output.fd.sync()
    }
}

private fun stageNormalizedJpeg(source: File, target: File, maxEdge: Int) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source.path, bounds)
    if (bounds.outMimeType != "image/jpeg" || bounds.outWidth !in 1..maxEdge ||
        bounds.outHeight !in 1..maxEdge
    ) throw IOException("Downloaded photo is not a normalized JPEG.")
    val decoded = BitmapFactory.decodeFile(source.path) ?: throw IOException("Could not decode downloaded photo.")
    decoded.recycle()
    source.inputStream().use { input ->
        target.outputStream().use { output ->
            input.copyTo(output)
            output.fd.sync()
        }
    }
}
