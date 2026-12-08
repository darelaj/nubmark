package id.my.chromazone.nubmark.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import java.io.File

@Composable
internal fun KitPhotoImage(
    relativePath: String?,
    modifier: Modifier = Modifier,
    description: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(modifier) {
        KitPlaceholder(Modifier.matchParentSize())
        if (relativePath != null) {
            AsyncImage(
                model = File(LocalContext.current.filesDir, relativePath),
                contentDescription = description,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
            )
        }
    }
}
