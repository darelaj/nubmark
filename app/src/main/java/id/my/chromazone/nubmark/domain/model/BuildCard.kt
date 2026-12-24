package id.my.chromazone.nubmark.domain.model

import java.util.UUID

/** Text and photo for the picture of a finished build. All text is already in the app language. */
internal data class BuildCardContent(
    val name: String,
    val details: String,
    val facts: List<BuildCardFact>,
    val tagline: String,
    val photoPath: String?,
)

internal data class BuildCardFact(val label: String, val value: String)

/** Prefers a final photo, and the cover among equals. Expects the newest photo first. */
internal fun List<KitPhoto>.buildCardPhoto(coverId: UUID?): KitPhoto? {
    val cover = firstOrNull { it.id == coverId }
    return cover?.takeIf { it.type == KitPhotoType.FINAL }
        ?: firstOrNull { it.type == KitPhotoType.FINAL }
        ?: cover
        ?: firstOrNull()
}
