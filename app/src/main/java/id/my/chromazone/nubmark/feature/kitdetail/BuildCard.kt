package id.my.chromazone.nubmark.feature.kitdetail

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.NubmarkButton
import id.my.chromazone.nubmark.core.ui.formatBuildDuration
import id.my.chromazone.nubmark.core.ui.localizedBuildDate
import id.my.chromazone.nubmark.domain.model.BuildCardContent
import id.my.chromazone.nubmark.domain.model.BuildCardFact
import id.my.chromazone.nubmark.domain.model.buildCardPhoto
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.io.File
import java.math.BigInteger

/** Rendering while there is no [file] and it has not [failed]. */
internal data class BuildCard(
    val content: BuildCardContent,
    val file: File? = null,
    val failed: Boolean = false,
)

internal sealed interface BuildCardEvent {
    data class Create(val content: BuildCardContent) : BuildCardEvent
    data object Close : BuildCardEvent
}

/** Leaves out prices, shops, and notes, which are private. Unknown facts are omitted. */
@Composable
internal fun KitDetailState.Ready.buildCardContent(): BuildCardContent {
    val grade = kit.grade.name
    val gradeAndScale = kit.scale?.let { stringResource(R.string.kit_grade_scale, grade, it) } ?: grade
    val details = kit.series?.let { stringResource(R.string.kit_grade_scale, gradeAndScale, it) } ?: gradeAndScale
    val duration = sessions.fold(BigInteger.ZERO) { sum, session -> sum + BigInteger.valueOf(session.durationMs) }
    return BuildCardContent(
        name = kit.name,
        details = details,
        facts = listOfNotNull(
            kit.completedAt?.let { BuildCardFact(stringResource(R.string.kit_fact_finished), localizedBuildDate(it)) },
            duration.takeIf { it.signum() > 0 }?.let {
                BuildCardFact(stringResource(R.string.build_card_time), formatBuildDuration(it))
            },
        ),
        tagline = stringResource(R.string.build_card_tagline),
        photoPath = photos.buildCardPhoto(kit.coverPhotoId)?.relativePath,
    )
}

@Composable
internal fun BuildCardDialog(card: BuildCard, onEvent: (BuildCardEvent) -> Unit, onShare: (File) -> Unit) {
    Dialog(
        onDismissRequest = { onEvent(BuildCardEvent.Close) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton(onClick = { onEvent(BuildCardEvent.Close) }) { Text(stringResource(R.string.form_close)) }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        card.file != null -> AsyncImage(
                            model = card.file,
                            contentDescription = stringResource(R.string.build_card_preview, card.content.name),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                        card.failed -> Text(
                            stringResource(R.string.build_card_error),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        else -> {
                            val label = stringResource(R.string.build_card_loading)
                            CircularProgressIndicator(Modifier.semantics { contentDescription = label })
                        }
                    }
                }
                if (card.file != null) {
                    NubmarkButton(stringResource(R.string.build_card_send), onClick = { onShare(card.file) })
                } else if (card.failed) {
                    NubmarkButton(
                        stringResource(R.string.kit_list_retry),
                        onClick = { onEvent(BuildCardEvent.Create(card.content)) },
                    )
                }
            }
        }
    }
}

/** Opens the Android share sheet. The chosen app may read this one file. */
internal fun Context.shareBuildCard(file: File) {
    val uri = FileProvider.getUriForFile(this, "$packageName.share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, null))
}

@Preview(showBackground = true)
@Composable
private fun BuildCardErrorPreview() = NubmarkTheme {
    BuildCardDialog(BuildCard(BuildCardContent("Model kit", "HG", emptyList(), "", null), failed = true), {}, {})
}
