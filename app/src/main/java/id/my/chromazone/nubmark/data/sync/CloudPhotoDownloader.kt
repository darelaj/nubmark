package id.my.chromazone.nubmark.data.sync

import id.my.chromazone.nubmark.data.remote.CloudApi
import id.my.chromazone.nubmark.data.remote.CloudPhoto
import id.my.chromazone.nubmark.data.remote.CloudPhotoVariant
import id.my.chromazone.nubmark.data.remote.copyVerifiedPhoto
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal class CloudPhotoDownloader(
    private val api: CloudApi,
    private val cacheDir: File,
    private val io: CoroutineDispatcher,
) {
    /** Calls apply only after both private variants are verified. The files are transient. */
    suspend fun download(
        authorization: String,
        photo: CloudPhoto,
        stillAllowed: suspend () -> Boolean,
        apply: suspend (image: File, thumbnail: File) -> Unit,
    ): SyncCycleOutcome = withContext(io) {
        // WorkManager serializes this worker. This fixed staging directory also lets
        // the next attempt clear any files left by process death.
        val staging = File(cacheDir, "cloud-photo-download")
        try {
            if (!staging.deleteRecursively() || !staging.mkdirs()) return@withContext SyncCycleOutcome.RETRY
            val image = File(staging, "image.jpg")
            val thumbnail = File(staging, "thumbnail.jpg")
            for ((variant, output) in listOf(CloudPhotoVariant.FULL to image, CloudPhotoVariant.THUMBNAIL to thumbnail)) {
                if (!stillAllowed()) return@withContext SyncCycleOutcome.COMPLETE
                val reply = api.downloadPhoto(authorization, photo.kitId, photo.id, variant.query)
                if (!reply.isSuccessful) {
                    reply.errorBody()?.close()
                    return@withContext if (reply.code() == 401) SyncCycleOutcome.AUTH_REQUIRED
                    else SyncCycleOutcome.RETRY
                }
                val body = reply.body() ?: return@withContext SyncCycleOutcome.RETRY
                body.use { response ->
                    output.outputStream().use { target ->
                        response.copyVerifiedPhoto(reply.headers()["Content-Digest"], variant, target)
                    }
                }
            }
            if (stillAllowed()) apply(image, thumbnail)
            SyncCycleOutcome.COMPLETE
        } catch (_: IOException) {
            SyncCycleOutcome.RETRY
        } finally {
            staging.deleteRecursively()
        }
    }
}
