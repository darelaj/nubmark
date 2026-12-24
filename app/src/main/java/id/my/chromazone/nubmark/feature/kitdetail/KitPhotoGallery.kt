package id.my.chromazone.nubmark.feature.kitdetail

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.KitPhotoImage
import id.my.chromazone.nubmark.core.ui.NubmarkButton
import id.my.chromazone.nubmark.core.ui.alignTextButtonLabel
import id.my.chromazone.nubmark.domain.model.KitPhoto
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import java.util.UUID

@Composable
internal fun KitPhotoHero(photos: List<KitPhoto>, coverId: UUID?, onOpen: (KitPhoto) -> Unit) {
    if (photos.isEmpty()) {
        KitPhotoImage(
            relativePath = null,
            modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f),
            shape = MaterialTheme.shapes.medium,
        )
        return
    }
    val coverIndex = photos.indexOfFirst { it.id == coverId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = coverIndex) { photos.size }
    LaunchedEffect(coverId) { pager.scrollToPage(coverIndex) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalPager(state = pager, pageSpacing = 8.dp, key = { photos[it].id }) { index ->
            val photo = photos[index]
            KitPhotoImage(
                relativePath = photo.thumbnailPath,
                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clickable { onOpen(photo) },
                description = stringResource(R.string.photo_view, stringResource(photo.type.label())),
                shape = MaterialTheme.shapes.medium,
            )
        }
        if (photos.size > 1) {
            Text(
                stringResource(R.string.photo_page, pager.currentPage + 1, photos.size),
                modifier = Modifier.align(Alignment.CenterHorizontally),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun LazyListScope.kitPhotoGallery(
    photos: List<KitPhoto>,
    coverId: UUID?,
    enabled: Boolean,
    onAdd: () -> Unit,
    onOpen: (KitPhoto) -> Unit,
    onCover: (KitPhoto) -> Unit,
    onRemove: (KitPhoto) -> Unit,
) {
    item(key = "galleryActions") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NubmarkButton(stringResource(R.string.photo_add), onAdd, enabled = enabled)
            if (photos.isEmpty()) {
                Text(
                    stringResource(R.string.photo_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    items(photos, key = { it.id.toString() }) { photo ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            KitPhotoImage(
                relativePath = photo.thumbnailPath,
                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clickable { onOpen(photo) },
                description = stringResource(R.string.photo_view, stringResource(photo.type.label())),
                shape = RectangleShape,
            )
            Column(
                Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(photo.type.label()), style = MaterialTheme.typography.titleMedium)
                if (photo.id == coverId) {
                    Text(
                        stringResource(R.string.photo_cover),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                FlowRow(Modifier.alignTextButtonLabel(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (photo.id != coverId) {
                        TextButton(onClick = { onCover(photo) }, enabled = enabled) {
                            Text(stringResource(R.string.photo_set_cover))
                        }
                    }
                    TextButton(onClick = { onRemove(photo) }, enabled = enabled) {
                        Text(stringResource(R.string.photo_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PhotoTypeDialog(onDismiss: () -> Unit, onSelect: (KitPhotoType) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.photo_type)) },
        text = {
            Column {
                KitPhotoType.entries.forEach { type ->
                    TextButton(onClick = { onSelect(type) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(type.label()))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.form_cancel)) }
        },
    )
}

@Composable
internal fun FullKitPhoto(photo: KitPhoto, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.form_close)) }
                KitPhotoImage(
                    relativePath = photo.relativePath,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    description = stringResource(photo.type.label()),
                    contentScale = ContentScale.Fit,
                    shape = RectangleShape,
                )
            }
        }
    }
}

@StringRes
internal fun KitPhotoType.label(): Int = when (this) {
    KitPhotoType.BOX -> R.string.photo_type_box
    KitPhotoType.WIP -> R.string.photo_type_wip
    KitPhotoType.FINAL -> R.string.photo_type_final
}
