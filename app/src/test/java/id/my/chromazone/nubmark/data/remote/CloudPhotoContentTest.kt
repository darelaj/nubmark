package id.my.chromazone.nubmark.data.remote

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudPhotoContentTest {
    @Test
    fun validatesTheExactBytesReturnedByThePrivateThumbnailRoute() = runBlocking {
        val payload = byteArrayOf(-1, -40, 23, 42, -1, -39)
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setHeader("Content-Type", "image/jpeg")
                    .setHeader("Content-Digest", digest(payload))
                    .setChunkedBody(Buffer().write(payload), 2),
            )
            val variant = CloudPhotoVariant.THUMBNAIL
            val reply = createCloudApi(server.url("/")).downloadPhoto("Bearer fixture", "kit", "photo", variant.query)
            val output = ByteArrayOutputStream()
            requireNotNull(reply.body()).copyVerifiedPhoto(reply.headers()["Content-Digest"], variant, output)
            assertArrayEquals(payload, output.toByteArray())
        }
    }

    @Test
    fun rejectsMissingDigestAndMismatchedBytes() {
        val payload = byteArrayOf(8, 42)
        for (header in listOf(null, "sha-256=:invalid:", digest(byteArrayOf(8, 41)))) {
            assertThrows(IOException::class.java) {
                payload.toResponseBody("image/jpeg".toMediaType())
                    .copyVerifiedPhoto(header, CloudPhotoVariant.FULL, ByteArrayOutputStream())
            }
        }
    }

    @Test
    fun enforcesThumbnailLimitEvenWithoutALengthHeader() = runBlocking {
        val variant = CloudPhotoVariant.THUMBNAIL
        val payload = ByteArray(variant.maxBytes.toInt() + 1)
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setHeader("Content-Type", "image/jpeg")
                    .setHeader("Content-Digest", digest(payload))
                    .setChunkedBody(Buffer().write(payload), 4096),
            )
            val reply = createCloudApi(server.url("/")).downloadPhoto("Bearer fixture", "kit", "photo", variant.query)
            assertThrows(IOException::class.java) {
                requireNotNull(reply.body()).copyVerifiedPhoto(
                    reply.headers()["Content-Digest"], variant, ByteArrayOutputStream(),
                )
            }
        }
        Unit
    }

    private fun digest(payload: ByteArray): String =
        "sha-256=:" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(payload)) + ":"
}
