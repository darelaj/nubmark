package id.my.chromazone.nubmark.domain.repository

import id.my.chromazone.nubmark.domain.model.KitPhoto
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal fun interface PhotoSource {
    fun open(): InputStream
}

internal interface KitPhotoRepository {
    fun observe(kitId: UUID): Flow<List<KitPhoto>>

    suspend fun importPhoto(
        kitId: UUID,
        type: KitPhotoType,
        entryId: UUID?,
        source: PhotoSource,
        timestamp: Long,
    ): Boolean

    suspend fun setCover(kitId: UUID, photoId: UUID, timestamp: Long): Boolean
    suspend fun remove(kitId: UUID, photoId: UUID, timestamp: Long): Boolean
    suspend fun cleanOrphans()
}
