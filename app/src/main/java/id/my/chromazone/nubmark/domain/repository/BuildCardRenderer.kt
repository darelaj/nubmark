package id.my.chromazone.nubmark.domain.repository

import id.my.chromazone.nubmark.domain.model.BuildCardContent
import java.io.File

internal fun interface BuildCardRenderer {
    /** Saves the card as a new JPEG that other apps can be allowed to read. */
    suspend fun render(content: BuildCardContent): File
}
