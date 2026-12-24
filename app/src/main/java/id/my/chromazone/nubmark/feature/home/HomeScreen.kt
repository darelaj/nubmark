package id.my.chromazone.nubmark.feature.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.BuildProgressBar
import id.my.chromazone.nubmark.core.ui.KitCardName
import id.my.chromazone.nubmark.core.ui.KitMetadata
import id.my.chromazone.nubmark.core.ui.KitPhotoImage
import id.my.chromazone.nubmark.core.ui.KitStatusBadge
import id.my.chromazone.nubmark.core.ui.ListMessage
import id.my.chromazone.nubmark.core.ui.NubmarkBrandTopBar
import id.my.chromazone.nubmark.core.ui.SectionTitle
import id.my.chromazone.nubmark.core.ui.StatisticsValue
import id.my.chromazone.nubmark.core.ui.StatusShareBar
import id.my.chromazone.nubmark.core.ui.TopBarAddButton
import id.my.chromazone.nubmark.core.ui.accentColor
import id.my.chromazone.nubmark.core.ui.formatBuildDuration
import id.my.chromazone.nubmark.core.ui.formatRupiah
import id.my.chromazone.nubmark.core.ui.label
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.Greeting
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import id.my.chromazone.nubmark.domain.usecase.HomeSummary
import id.my.chromazone.nubmark.domain.usecase.StatisticsTotals
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.text.NumberFormat
import java.util.UUID

private val summaryStatuses = listOf(KitStatus.BACKLOG, KitStatus.BUILDING, KitStatus.COMPLETED)

internal enum class HomeShortcut(@get:StringRes val label: Int, @get:DrawableRes val icon: Int) {
    COLLECTION(R.string.home_open_collection, R.drawable.ic_nav_collection),
    WISHLIST(R.string.home_open_wishlist, R.drawable.ic_nav_wishlist),
    BUILDS(R.string.home_open_builds, R.drawable.ic_nav_builds),
    STATISTICS(R.string.home_open_statistics, R.drawable.ic_statistics),
}

@Composable
internal fun HomeRoute(
    onAdd: () -> Unit,
    onOpenCollection: (KitStatus?) -> Unit,
    onOpenKit: (Kit) -> Unit,
    onShortcut: (HomeShortcut) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HomeScreen(state, viewModel::onEvent, onAdd, onOpenCollection, onOpenKit, onShortcut = onShortcut)
}

@Composable
internal fun HomeScreen(
    state: HomeState,
    onEvent: (HomeEvent) -> Unit,
    onAdd: () -> Unit,
    onOpenCollection: (KitStatus?) -> Unit,
    onOpenKit: (Kit) -> Unit,
    modifier: Modifier = Modifier,
    onShortcut: (HomeShortcut) -> Unit = {},
) {
    Column(modifier.fillMaxSize()) {
        NubmarkBrandTopBar {
            if (state is HomeState.Ready && state.summary.totalOwned > 0) {
                TopBarAddButton(stringResource(R.string.form_title_collection), onAdd)
            }
        }

        when (state) {
            HomeState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val label = stringResource(R.string.kit_list_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = label })
            }
            HomeState.Failed -> ListMessage(
                icon = R.drawable.ic_collection_info,
                title = R.string.kit_list_error_title,
                detail = R.string.home_error_detail,
                action = R.string.kit_list_retry,
                onAction = { onEvent(HomeEvent.RETRY) },
            )
            is HomeState.Ready -> if (state.summary.totalOwned == 0) {
                ListMessage(
                    icon = R.drawable.ic_collection_box,
                    title = R.string.home_empty_title,
                    detail = R.string.home_empty_detail,
                    action = R.string.collection_first_kit,
                    onAction = onAdd,
                )
            } else {
                HomeDashboard(state, onOpenCollection, onOpenKit, onShortcut)
            }
        }
    }
}

@Composable
private fun HomeDashboard(
    state: HomeState.Ready,
    onOpenCollection: (KitStatus?) -> Unit,
    onOpenKit: (Kit) -> Unit,
    onShortcut: (HomeShortcut) -> Unit,
) {
    val summary = state.summary
    val colors = MaterialTheme.colorScheme
    val numberFormat = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0])
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HomeGreeting(state.greeting)

        Surface(
            onClick = { onOpenCollection(null) },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = colors.primaryContainer,
            contentColor = colors.onSurface,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.title_collection),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            numberFormat.format(summary.totalOwned),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.primary,
                        )
                        Text(stringResource(R.string.home_total_kits), style = MaterialTheme.typography.bodyMedium)
                    }
                    summary.featuredPhotoId?.let {
                        KitPhotoImage(
                            kitPhotoPath(it, thumbnail = true),
                            Modifier.size(96.dp),
                        )
                    }
                }
                StatusShareBar(summary.statusCounts)
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 3,
        ) {
            summaryStatuses.forEach { status ->
                StatusTile(
                    status = status,
                    count = numberFormat.format(summary.statusCounts.getOrDefault(status, 0)),
                    onClick = { onOpenCollection(status) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        state.statistics?.let { HomeTotals(it) }
        HomeShortcuts(onShortcut)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.sort_recent))
            summary.recentKits.forEach { kit ->
                key(kit.id) {
                    val progress = state.progress[kit.id].takeIf { kit.status == KitStatus.BUILDING }
                    RecentKitCard(kit, progress, onClick = { onOpenKit(kit) })
                }
            }
        }
    }
}

@Composable
private fun HomeGreeting(greeting: Greeting) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(greeting.label()), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.home_greeting_prompt),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@StringRes
private fun Greeting.label(): Int = when (this) {
    Greeting.MORNING -> R.string.home_greeting_morning
    Greeting.MIDDAY -> R.string.home_greeting_midday
    Greeting.AFTERNOON -> R.string.home_greeting_afternoon
    Greeting.EVENING -> R.string.home_greeting_evening
}

@Composable
private fun HomeTotals(totals: StatisticsTotals) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.home_statistics_heading))
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatisticsValue(stringResource(R.string.statistics_time), formatBuildDuration(totals.durationMs))
                StatisticsValue(stringResource(R.string.expense_total), formatRupiah(totals.spending))
            }
        }
    }
}

@Composable
private fun HomeShortcuts(onShortcut: (HomeShortcut) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.home_shortcuts))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
        ) {
            HomeShortcut.entries.forEach { shortcut ->
                OutlinedCard(onClick = { onShortcut(shortcut) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Row(
                        Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painterResource(shortcut.icon),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(stringResource(shortcut.label), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusTile(
    status: KitStatus,
    count: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(onClick = onClick, modifier = modifier) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(count, style = MaterialTheme.typography.headlineSmall, color = status.accentColor())
            Text(
                stringResource(status.label()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentKitCard(kit: Kit, progress: BuildProgress?, onClick: () -> Unit) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitPhotoImage(kit.coverPhotoId?.let { kitPhotoPath(it, thumbnail = true) }, Modifier.size(56.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KitCardName(kit.name)
                KitMetadata(kit)
                KitStatusBadge(kit.status)
                progress?.let { BuildProgressBar(it) }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeEmptyPreview() = NubmarkTheme {
    HomeScreen(HomeState.Ready(HomeSummary(0, emptyMap(), emptyList())), {}, {}, {}, {})
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun HomeDashboardPreview() = NubmarkTheme {
    val kit = Kit(
        id = UUID(0, 1),
        name = "Model kit",
        grade = KitGrade.HG,
        scale = "1/144",
        status = KitStatus.BUILDING,
        createdAt = 0,
        updatedAt = 0,
    )
    val summary = HomeSummary(1, mapOf(kit.status to 1), listOf(kit))
    HomeScreen(HomeState.Ready(summary, statistics = StatisticsTotals()), {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun HomeErrorPreview() = NubmarkTheme {
    HomeScreen(HomeState.Failed, {}, {}, {}, {})
}
