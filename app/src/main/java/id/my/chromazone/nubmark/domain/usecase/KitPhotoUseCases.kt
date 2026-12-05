package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.repository.KitPhotoRepository
import id.my.chromazone.nubmark.domain.repository.PhotoSource
import java.time.Clock
import java.util.UUID

internal class KitPhotoUseCases(
    private val repository: KitPhotoRepository,
    private val clock: Clock,
) {
    fun observe(kitId: UUID) = repository.observe(kitId)

    suspend fun importPhoto(kitId: UUID, type: KitPhotoType, entryId: UUID?, source: PhotoSource): Boolean =
        repository.importPhoto(kitId, type, entryId, source, clock.millis())

    suspend fun setCover(kitId: UUID, photoId: UUID): Boolean =
        repository.setCover(kitId, photoId, clock.millis())

    suspend fun remove(kitId: UUID, photoId: UUID): Boolean =
        repository.remove(kitId, photoId, clock.millis())

    suspend fun cleanOrphans() = repository.cleanOrphans()
}
