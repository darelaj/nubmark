package id.my.chromazone.nubmark.feature.kitdetail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.KitStatusBadge
import id.my.chromazone.nubmark.core.ui.ListMessage
import id.my.chromazone.nubmark.core.ui.NubmarkOutlinedButton
import id.my.chromazone.nubmark.core.ui.NubmarkTopBar
import id.my.chromazone.nubmark.core.ui.localizedBuildDate
import id.my.chromazone.nubmark.core.ui.localizedPurchaseDate
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhoto
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.allDone
import id.my.chromazone.nubmark.feature.timer.KitTimerPanel
import id.my.chromazone.nubmark.feature.timer.buildSessions
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.io.File
import java.util.UUID

@Composable
internal fun KitDetailRoute(
    onBack: () -> Unit,
    onEdit: (UUID) -> Unit,
    onOpenExpenses: (UUID) -> Unit,
    viewModel: KitDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val editor by viewModel.journalEditor.collectAsStateWithLifecycle()
    val card by viewModel.buildCard.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var choosingType by rememberSaveable { mutableStateOf(false) }
    var entryId by rememberSaveable { mutableStateOf<String?>(null) }
    var photoType by rememberSaveable { mutableStateOf(KitPhotoType.WIP) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.onPhotoEvent(KitPhotoEvent.Import(uri, photoType, entryId?.let(UUID::fromString)))
        }
        entryId = null
    }
    KitDetailScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onEdit = onEdit,
        onOpenExpenses = onOpenExpenses,
        journalEditor = editor,
        onJournalEvent = viewModel::onJournalEvent,
        onPickPhoto = { target ->
            entryId = target?.toString()
            choosingType = true
        },
        onPhotoEvent = viewModel::onPhotoEvent,
        buildCard = card,
        onBuildCardEvent = viewModel::onBuildCardEvent,
        onShareCard = { context.shareBuildCard(it) },
        timerPanel = { kit, enabled -> KitTimerPanel(kit, enabled) },
    )
    if (choosingType) {
        PhotoTypeDialog(
            onDismiss = {
                choosingType = false
                entryId = null
            },
            onSelect = { type ->
                photoType = type
                choosingType = false
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            },
        )
    }
}

@Composable
internal fun KitDetailScreen(
    state: KitDetailState,
    onEvent: (KitDetailEvent) -> Unit,
    onBack: () -> Unit,
    onEdit: (UUID) -> Unit,
    modifier: Modifier = Modifier,
    journalEditor: JournalEditor? = null,
    onJournalEvent: (JournalEvent) -> Unit = {},
    onPickPhoto: (UUID?) -> Unit = {},
    onPhotoEvent: (KitPhotoEvent) -> Unit = {},
    onOpenExpenses: (UUID) -> Unit = {},
    buildCard: BuildCard? = null,
    onBuildCardEvent: (BuildCardEvent) -> Unit = {},
    onShareCard: (File) -> Unit = {},
    timerPanel: @Composable (Kit, Boolean) -> Unit = { _, _ -> },
) {
    Column(modifier.fillMaxSize()) {
        NubmarkTopBar(stringResource(R.string.kit_detail_title), onBack = onBack) {
            if (state is KitDetailState.Ready) {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = state.mutation != DetailMutation.SAVING && state.photoMutation != DetailMutation.SAVING,
                    onClick = { onEdit(state.kit.id) },
                ) {
                    Text(stringResource(R.string.kit_edit))
                }
            }
        }
        when (state) {
            KitDetailState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val label = stringResource(R.string.kit_detail_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = label })
            }
            KitDetailState.Missing -> ListMessage(
                icon = R.drawable.ic_collection_box,
                title = R.string.kit_detail_missing_title,
                detail = R.string.kit_detail_missing_body,
                action = R.string.form_back,
                onAction = onBack,
            )
            KitDetailState.Failed -> ListMessage(
                icon = R.drawable.ic_collection_info,
                title = R.string.form_load_error,
                detail = R.string.kit_detail_error_body,
                action = R.string.kit_list_retry,
                onAction = { onEvent(KitDetailEvent.Retry) },
            )
            is KitDetailState.Ready -> {
                KitDetailContent(
                    state, onEvent, onJournalEvent, onPickPhoto, onPhotoEvent, onOpenExpenses,
                    onBuildCardEvent, timerPanel,
                )
                journalEditor?.let { JournalEditorDialog(it, onJournalEvent) }
                buildCard?.let { BuildCardDialog(it, onBuildCardEvent, onShareCard) }
            }
        }
    }
}

private enum class KitDetailTab(@get:StringRes val label: Int) {
    OVERVIEW(R.string.kit_detail_overview),
    JOURNAL(R.string.kit_detail_journal),
    PHOTOS(R.string.kit_detail_photos),
    NOTES(R.string.kit_detail_notes),
}

@Composable
private fun KitDetailContent(
    state: KitDetailState.Ready,
    onEvent: (KitDetailEvent) -> Unit,
    onJournalEvent: (JournalEvent) -> Unit,
    onPickPhoto: (UUID?) -> Unit,
    onPhotoEvent: (KitPhotoEvent) -> Unit,
    onOpenExpenses: (UUID) -> Unit,
    onBuildCardEvent: (BuildCardEvent) -> Unit,
    timerPanel: @Composable (Kit, Boolean) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(KitDetailTab.OVERVIEW) }
    var viewingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var removingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val enabled = state.photoMutation != DetailMutation.SAVING
    val openPhoto: (KitPhoto) -> Unit = { viewingPhoto = it.id.toString() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "kitHeader") { KitDetailHeader(state.kit, state.purchasedAt, state.photos, openPhoto) }
        item(key = "detailTabs") {
            SecondaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                KitDetailTab.entries.forEach { option ->
                    Tab(
                        selected = tab == option,
                        onClick = { tab = option },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(option.label),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        if (state.photoMutation != DetailMutation.IDLE) {
            item(key = "photoStatus") {
                val saving = state.photoMutation == DetailMutation.SAVING
                Text(
                    stringResource(if (saving) R.string.photo_saving else R.string.photo_error),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (saving) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        when (tab) {
            KitDetailTab.OVERVIEW -> item(key = "kitOverview") { KitOverview(state, onEvent, onBuildCardEvent, timerPanel) }
            KitDetailTab.JOURNAL -> {
                buildJournal(
                    state.entries, state.photos.groupBy { it.entryId }, enabled, onJournalEvent, onPickPhoto, openPhoto,
                )
                buildSessions(state.sessions)
            }
            KitDetailTab.PHOTOS -> kitPhotoGallery(
                photos = state.photos,
                coverId = state.kit.coverPhotoId,
                enabled = enabled,
                onAdd = { onPickPhoto(null) },
                onOpen = openPhoto,
                onCover = { onPhotoEvent(KitPhotoEvent.UseAsCover(it.id)) },
                onRemove = { removingPhoto = it.id.toString() },
            )
            KitDetailTab.NOTES -> {
                item(key = "kitExpenses") {
                    NubmarkOutlinedButton(stringResource(R.string.expense_view_kit), onClick = { onOpenExpenses(state.kit.id) })
                }
                item(key = "kitNotes") {
                    Text(
                        state.kit.notes ?: stringResource(R.string.kit_detail_notes_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = with(MaterialTheme.colorScheme) {
                            if (state.kit.notes == null) onSurfaceVariant else onSurface
                        },
                    )
                }
            }
        }
    }
    state.photos.firstOrNull { it.id.toString() == viewingPhoto }?.let { photo ->
        FullKitPhoto(photo, onClose = { viewingPhoto = null })
    }
    state.photos.firstOrNull { it.id.toString() == removingPhoto }?.let { photo ->
        AlertDialog(
            onDismissRequest = { removingPhoto = null },
            title = { Text(stringResource(R.string.photo_remove_title)) },
            confirmButton = {
                TextButton(onClick = {
                    removingPhoto = null
                    onPhotoEvent(KitPhotoEvent.Remove(photo.id))
                }) {
                    Text(stringResource(R.string.form_confirm_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { removingPhoto = null }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
private fun KitDetailHeader(kit: Kit, purchasedAt: Long?, photos: List<KitPhoto>, onOpenPhoto: (KitPhoto) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        KitPhotoHero(photos, kit.coverPhotoId, onOpenPhoto)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                kit.name,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            kit.series?.let { series ->
                Text(
                    series,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            KitStatusBadge(kit.status)
        }
        KitFacts(kit, purchasedAt)
    }
}

@Composable
private fun KitFacts(kit: Kit, purchasedAt: Long?) {
    val facts = listOfNotNull(
        R.string.kit_fact_grade to kit.grade.name,
        kit.scale?.let { R.string.kit_fact_scale to it },
        purchasedAt?.let { R.string.kit_fact_purchased to localizedPurchaseDate(it) },
        kit.startedAt?.let { R.string.kit_fact_started to localizedBuildDate(it) },
        kit.completedAt?.let { R.string.kit_fact_finished to localizedBuildDate(it) },
    )
    val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 3
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            facts.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { (label, value) ->
                        Column(
                            Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(value, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    // Keeps a short last row aligned with the columns above it.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun KitOverview(
    state: KitDetailState.Ready,
    onEvent: (KitDetailEvent) -> Unit,
    onBuildCardEvent: (BuildCardEvent) -> Unit,
    timerPanel: @Composable (Kit, Boolean) -> Unit,
) {
    val cardContent = state.buildCardContent()
    val kit = state.kit
    val enabled = state.mutation != DetailMutation.SAVING
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BuildStatusActions(kit, enabled, onEvent) { onBuildCardEvent(BuildCardEvent.Create(cardContent)) }
        if (state.mutation == DetailMutation.FAILED) {
            Text(
                stringResource(R.string.build_save_error),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        timerPanel(kit, enabled)
        if (kit.status != KitStatus.BACKLOG || kit.startedAt != null || state.stages.isNotEmpty()) {
            BuildChecklist(state.stages, state.progress, kit.status == KitStatus.BUILDING, enabled, onEvent)
        }
        if (kit.status == KitStatus.BUILDING && state.progress.allDone) {
            CompleteBuildOffer(enabled, onEvent)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun KitDetailPreview() = NubmarkTheme {
    val kit = Kit(
        id = UUID(0, 1),
        name = "Model kit",
        grade = KitGrade.HG,
        scale = "1/144",
        series = "Series",
        status = KitStatus.BUILDING,
        notes = "Panel lines are ready for cleanup.",
        createdAt = 0,
        updatedAt = 0,
    )
    KitDetailScreen(KitDetailState.Ready(kit), {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun MissingKitPreview() = NubmarkTheme {
    KitDetailScreen(KitDetailState.Missing, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun KitDetailErrorPreview() = NubmarkTheme {
    KitDetailScreen(KitDetailState.Failed, {}, {}, {})
}
