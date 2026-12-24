package id.my.chromazone.nubmark.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.ui.theme.NubmarkGreen
import id.my.chromazone.nubmark.ui.theme.NubmarkGreenTint

@Composable
internal fun KitCardName(name: String) {
    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun KitMetadata(kit: Kit) {
    val grade = kit.grade.name
    val metadata = kit.scale?.let { stringResource(R.string.kit_grade_scale, grade, it) } ?: grade
    Text(metadata, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun KitPlaceholder(modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.small) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant, shape = shape) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_collection_box),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun KitStatusBadge(status: KitStatus) {
    val colors = MaterialTheme.colorScheme
    val (background, content) = when (status) {
        KitStatus.BUILDING -> colors.primaryContainer to colors.primary
        KitStatus.COMPLETED -> NubmarkGreenTint to NubmarkGreen
        else -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = background, contentColor = content) {
        Text(
            stringResource(status.label()),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun ListMessage(
    @DrawableRes icon: Int?,
    @StringRes title: Int,
    @StringRes detail: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (icon == null) 8.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Spacer(Modifier.height(76.dp))
            Surface(
                modifier = Modifier.size(96.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(icon), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        NubmarkButton(stringResource(action), onAction)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun KitStatus.accentColor(): Color = when (this) {
    KitStatus.BUILDING -> MaterialTheme.colorScheme.primary
    KitStatus.COMPLETED -> NubmarkGreen
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@StringRes
internal fun KitStatus.label(): Int = when (this) {
    KitStatus.BACKLOG -> R.string.status_backlog
    KitStatus.BUILDING -> R.string.status_building
    KitStatus.COMPLETED -> R.string.status_completed
    KitStatus.WISHLIST -> R.string.tab_wishlist
}
