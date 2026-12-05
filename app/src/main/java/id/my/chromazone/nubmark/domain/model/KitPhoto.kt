package id.my.chromazone.nubmark.domain.model

import java.util.UUID

internal enum class KitPhotoType { BOX, WIP, FINAL }

internal data class KitPhoto(
    val id: UUID,
    val type: KitPhotoType,
    val entryId: UUID?,
    val relativePath: String,
    val thumbnailPath: String,
)

internal const val KIT_PHOTO_DIRECTORY = "kit-photos"

internal fun kitPhotoPath(id: UUID, thumbnail: Boolean): String {
    val filename = if (thumbnail) "thumbnail.jpg" else "image.jpg"
    return "$KIT_PHOTO_DIRECTORY/$id/$filename"
}
