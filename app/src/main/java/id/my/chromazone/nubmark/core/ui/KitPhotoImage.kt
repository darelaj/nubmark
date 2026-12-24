package id.my.chromazone.nubmark.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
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
    shape: Shape = MaterialTheme.shapes.small,
) {
    Box(Modifier.clip(shape).then(modifier)) {
        // A fitted photo leaves empty space around it, where the placeholder would show.
        if (relativePath == null || contentScale != ContentScale.Fit) {
            KitPlaceholder(Modifier.matchParentSize(), shape)
        }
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
