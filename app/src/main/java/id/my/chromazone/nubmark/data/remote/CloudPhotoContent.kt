package id.my.chromazone.nubmark.data.remote

import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64
import okhttp3.ResponseBody

internal enum class CloudPhotoVariant(val query: String?, val maxBytes: Long) {
    FULL(null, 10 * 1024 * 1024),
    THUMBNAIL("thumbnail", 1024 * 1024),
}

/** The caller stages this output and discards it if validation fails. */
internal fun ResponseBody.copyVerifiedPhoto(
    contentDigest: String?,
    variant: CloudPhotoVariant,
    destination: OutputStream,
): Unit = use { response ->
    val encoded = contentDigest?.let { PhotoDigest.matchEntire(it)?.groupValues?.get(1) }
        ?: throw IOException("Missing SHA-256 digest for photo.")
    val expectedDigest = Base64.getDecoder().decode(encoded)
    val size = response.contentLength()
    if (response.contentType()?.let { it.type == "image" && it.subtype == "jpeg" } != true ||
        size == 0L || size > variant.maxBytes
    ) throw IOException("Unsupported photo content.")

    var copied = 0L
    val actualDigest = MessageDigest.getInstance("SHA-256")
    val input = response.byteStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        copied += count
        if (copied > variant.maxBytes) throw IOException("Photo exceeded its byte limit.")
        actualDigest.update(buffer, 0, count)
        destination.write(buffer, 0, count)
    }
    if (copied == 0L || (size >= 0 && copied != size) ||
        !MessageDigest.isEqual(expectedDigest, actualDigest.digest())
    ) throw IOException("Photo content did not match its digest or size.")
}

private val PhotoDigest = Regex("sha-256=:([A-Za-z0-9+/]{43}=):")
