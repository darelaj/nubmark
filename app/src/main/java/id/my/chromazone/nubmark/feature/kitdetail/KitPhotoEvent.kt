package id.my.chromazone.nubmark.feature.kitdetail

import android.net.Uri
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import java.util.UUID

internal sealed interface KitPhotoEvent {
    data class Import(val uri: Uri, val type: KitPhotoType, val entryId: UUID?) : KitPhotoEvent
    data class UseAsCover(val photoId: UUID) : KitPhotoEvent
    data class Remove(val photoId: UUID) : KitPhotoEvent
}
