package id.my.chromazone.nubmark.feature.builds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.KitMetadata
import id.my.chromazone.nubmark.core.ui.KitPhotoImage
import id.my.chromazone.nubmark.core.ui.ListMessage
import id.my.chromazone.nubmark.core.ui.localizedPercent
import id.my.chromazone.nubmark.domain.model.ActiveBuild
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

@Composable
internal fun BuildsRoute(
    onOpenCollection: () -> Unit,
    onOpenKit: (UUID) -> Unit,
    viewModel: BuildsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BuildsScreen(state, viewModel::onEvent, onOpenCollection, onOpenKit)
}

@Composable
internal fun BuildsScreen(
    state: BuildsState,
    onEvent: (BuildsEvent) -> Unit,
    onOpenCollection: () -> Unit,
    onOpenKit: (UUID) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                stringResource(R.string.title_builds),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        }
        when (state) {
            BuildsState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val label = stringResource(R.string.kit_list_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = label })
            }
            BuildsState.Failed -> ListMessage(
                icon = R.drawable.ic_collection_info,
                title = R.string.kit_list_error_title,
                detail = R.string.builds_error_detail,
                action = R.string.kit_list_retry,
                onAction = { onEvent(BuildsEvent.RETRY) },
            )
            is BuildsState.Ready -> if (state.builds.isEmpty()) {
                ListMessage(
                    icon = R.drawable.ic_nav_builds,
                    title = R.string.empty_builds,
                    detail = R.string.builds_empty_detail,
                    action = R.string.builds_browse_collection,
                    onAction = onOpenCollection,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.builds, key = { it.kit.id.toString() }) { build ->
                        ActiveBuildCard(build, onOpen = { onOpenKit(build.kit.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveBuildCard(build: ActiveBuild, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val kit = build.kit
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitPhotoImage(kit.coverPhotoId?.let { kitPhotoPath(it, thumbnail = true) }, Modifier.size(56.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(kit.name, style = MaterialTheme.typography.titleMedium)
                    KitMetadata(kit)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    Text(
                        build.progress.localizedPercent(),
                        modifier = Modifier.clearAndSetSemantics {},
                        style = MaterialTheme.typography.labelMedium,
                    )
                    CircularProgressIndicator(
                        progress = { build.progress.percent / 100f },
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.builds_stages_completed, build.progress.done, build.progress.applicable),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    kit.startedAt?.let { start ->
                        val localDate = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate()
                        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(localDate)
                        Text(
                            stringResource(R.string.builds_started, date),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyBuildsPreview() = NubmarkTheme {
    BuildsScreen(BuildsState.Ready(emptyList()), {}, {}, {})
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun ActiveBuildsPreview() = NubmarkTheme {
    val kit = Kit(UUID(0, 1), "Model kit", KitGrade.HG, status = KitStatus.BUILDING, createdAt = 0, updatedAt = 0)
    BuildsScreen(BuildsState.Ready(listOf(ActiveBuild(kit, BuildProgress(2, 7)))), {}, {}, {})
}
