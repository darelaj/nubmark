package id.my.chromazone.nubmark.feature.collection

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.BuildProgressBar
import id.my.chromazone.nubmark.core.ui.KitMetadata
import id.my.chromazone.nubmark.core.ui.KitPhotoImage
import id.my.chromazone.nubmark.core.ui.KitPlaceholder
import id.my.chromazone.nubmark.core.ui.KitStatusBadge
import id.my.chromazone.nubmark.core.ui.ListMessage
import id.my.chromazone.nubmark.core.ui.formatRupiah
import id.my.chromazone.nubmark.core.ui.label
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme

private val ownedStatuses = listOf(KitStatus.BACKLOG, KitStatus.BUILDING, KitStatus.COMPLETED)

@Composable
internal fun KitListRoute(
    wishlist: Boolean,
    onAdd: () -> Unit,
    onKitClick: (Kit) -> Unit,
    onMove: (Kit) -> Unit = {},
    viewModel: KitListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    KitListScreen(wishlist, state, viewModel::onEvent, onAdd, onKitClick, onMove)
}

@Composable
internal fun KitListScreen(
    wishlist: Boolean,
    state: KitListState,
    onEvent: (KitListEvent) -> Unit,
    onAdd: () -> Unit,
    onKitClick: (Kit) -> Unit,
    onMove: (Kit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(if (wishlist) R.string.title_wishlist else R.string.title_collection),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            if (!wishlist && state is KitListState.Ready && state.owned.total > 0) {
                GradeMenu(state.filters.grade, onGrade = { onEvent(KitListEvent.FilterGrade(it)) })
            }
            IconButton(onClick = onAdd) {
                Icon(
                    painterResource(R.drawable.ic_collection_plus),
                    stringResource(if (wishlist) R.string.form_title_wishlist else R.string.form_title_collection),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        when (state) {
            KitListState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val label = stringResource(R.string.kit_list_loading)
                    CircularProgressIndicator(Modifier.semantics { contentDescription = label })
                }
            }
            KitListState.Failed -> ListMessage(
                icon = R.drawable.ic_collection_info,
                title = R.string.kit_list_error_title,
                detail = R.string.kit_list_error_detail,
                action = R.string.kit_list_retry,
                onAction = { onEvent(KitListEvent.Retry) },
            )
            is KitListState.Ready -> ReadyKitList(wishlist, state, onEvent, onAdd, onKitClick, onMove)
        }
    }
}

@Composable
private fun ReadyKitList(
    wishlist: Boolean,
    state: KitListState.Ready,
    onEvent: (KitListEvent) -> Unit,
    onAdd: () -> Unit,
    onKitClick: (Kit) -> Unit,
    onMove: (Kit) -> Unit,
) {
    val data = if (wishlist) state.wishlist else state.owned
    if (data.total == 0) {
        ListMessage(
            icon = if (wishlist) R.drawable.ic_collection_heart else R.drawable.ic_collection_box,
            title = if (wishlist) R.string.empty_wishlist else R.string.collection_empty_title,
            detail = if (wishlist) R.string.wishlist_intro_body else R.string.collection_empty_detail,
            action = if (wishlist) R.string.form_title_wishlist else R.string.collection_first_kit,
            onAction = onAdd,
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (wishlist) {
            Text(
                stringResource(R.string.wishlist_caption),
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ListControls(wishlist, state.filters, data.total, onEvent)
        if (data.matching.isEmpty()) {
            ListMessage(
                icon = R.drawable.ic_collection_search_empty,
                title = R.string.kit_list_no_results,
                detail = R.string.kit_list_no_results_detail,
                action = R.string.kit_list_clear,
                onAction = { onEvent(KitListEvent.ClearFilters) },
            )
        } else {
            val amount = data.matching.size
            Text(
                pluralStringResource(
                    if (wishlist) R.plurals.wishlist_kit_count else R.plurals.collection_kit_count,
                    amount,
                    amount,
                ),
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            if (wishlist) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(data.matching, key = { it.id.toString() }) { kit ->
                        WishlistCard(kit, onEdit = { onKitClick(kit) }, onMove = { onMove(kit) })
                    }
                }
            } else {
                val cardWidth = if (LocalDensity.current.fontScale > 1.3f) 240.dp else 150.dp
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(cardWidth),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(data.matching, key = { it.id.toString() }) { kit ->
                        val progress = state.progress[kit.id].takeIf { kit.status == KitStatus.BUILDING }
                        CollectionCard(kit, progress, onOpen = { onKitClick(kit) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ListControls(
    wishlist: Boolean,
    filters: ListFilters,
    total: Int,
    onEvent: (KitListEvent) -> Unit,
) {
    val searchLabel = stringResource(if (wishlist) R.string.search_wishlist else R.string.search_collection)
    val colors = MaterialTheme.colorScheme
    TextField(
        value = filters.query,
        onValueChange = { onEvent(KitListEvent.Search(it)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
            .semantics { contentDescription = searchLabel },
        singleLine = true,
        placeholder = { Text(searchLabel) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_collection_search), null) },
        trailingIcon = if (filters.query.isNotEmpty()) {
            {
                IconButton(onClick = { onEvent(KitListEvent.Search("")) }) {
                    Icon(painterResource(R.drawable.ic_collection_close), stringResource(R.string.kit_list_clear_search))
                }
            }
        } else {
            null
        },
        shape = MaterialTheme.shapes.small,
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceVariant,
            unfocusedContainerColor = colors.surfaceVariant,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KitFilterChip(
                stringResource(R.string.kit_list_all, total),
                filters.status == null,
                onClick = { onEvent(KitListEvent.Filter(null)) },
            )
            if (!wishlist) {
                ownedStatuses.forEach { status ->
                    KitFilterChip(
                        stringResource(status.label()),
                        filters.status == status,
                        onClick = { onEvent(KitListEvent.Filter(status)) },
                    )
                }
            } else {
                KitFilterChip(
                    stringResource(R.string.sort_target_price),
                    filters.sort == KitSort.TARGET_PRICE,
                    onClick = {
                        onEvent(KitListEvent.Sort(
                            if (filters.sort == KitSort.TARGET_PRICE) KitSort.RECENT else KitSort.TARGET_PRICE,
                        ))
                    },
                )
            }
        }
        SortMenu(wishlist, onSort = { onEvent(KitListEvent.Sort(it)) })
    }
}

@Composable
private fun KitFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        shape = MaterialTheme.shapes.extraLarge,
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = colors.outlineVariant,
            selectedBorderColor = colors.primary,
            selectedBorderWidth = 1.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            labelColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.primary,
        ),
    )
}

@Composable
private fun GradeMenu(grade: KitGrade?, onGrade: (KitGrade?) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val allGrades = stringResource(R.string.kit_list_all_grades)
    val label = when (grade) {
        null -> allGrades
        KitGrade.OTHER -> grade.filterLabel()
        else -> stringResource(R.string.kit_list_grade, grade.name)
    }
    Box {
        KitFilterChip(label, selected = grade != null, onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + KitGrade.entries).forEach { option ->
                DropdownMenuItem(
                    text = { Text(option?.filterLabel() ?: allGrades) },
                    modifier = Modifier.semantics { selected = grade == option },
                    onClick = {
                        onGrade(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun KitGrade.filterLabel(): String =
    if (this == KitGrade.OTHER) stringResource(R.string.statistics_other_grade) else name

@Composable
private fun SortMenu(wishlist: Boolean, onSort: (KitSort) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_collection_sort), stringResource(R.string.kit_list_sort))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            KitSort.entries.filter { it != KitSort.TARGET_PRICE || wishlist }.forEach { sort ->
                DropdownMenuItem(text = { Text(stringResource(sort.label())) }, onClick = {
                    onSort(sort)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun CollectionCard(kit: Kit, progress: BuildProgress?, onOpen: () -> Unit) {
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitPhotoImage(
                kit.coverPhotoId?.let { kitPhotoPath(it, thumbnail = true) },
                Modifier.fillMaxWidth().height(100.dp),
            )
            Text(kit.name, style = MaterialTheme.typography.titleMedium)
            KitMetadata(kit)
            KitStatusBadge(kit.status)
            progress?.let { BuildProgressBar(it) }
        }
    }
}

@Composable
private fun WishlistCard(kit: Kit, onEdit: () -> Unit, onMove: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitPlaceholder(Modifier.size(68.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(kit.name, style = MaterialTheme.typography.titleMedium)
                KitMetadata(kit)
                kit.targetPrice?.let { target ->
                    Text(
                        stringResource(R.string.kit_target_amount, formatRupiah(target)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            EditKitButton(kit, onEdit)
        }
        val moveLabel = stringResource(R.string.wishlist_move_named, kit.name)
        TextButton(
            onClick = onMove,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
                .heightIn(min = 48.dp).semantics { contentDescription = moveLabel },
        ) {
            Text(stringResource(R.string.wishlist_move))
        }
    }
}

@Composable
private fun EditKitButton(kit: Kit, onEdit: () -> Unit) {
    val label = stringResource(R.string.kit_edit_named, kit.name)
    TextButton(
        onClick = onEdit,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = label },
    ) {
        Text(stringResource(R.string.kit_edit))
    }
}

@StringRes
private fun KitSort.label(): Int = when (this) {
    KitSort.RECENT -> R.string.sort_recent
    KitSort.NAME -> R.string.sort_name
    KitSort.GRADE -> R.string.sort_grade
    KitSort.TARGET_PRICE -> R.string.sort_target_price
}

@Preview(showBackground = true)
@Composable
private fun CollectionEmptyPreview() = NubmarkTheme {
    val empty = DisplayedKits(0, emptyList())
    KitListScreen(false, KitListState.Ready(empty, empty, ListFilters()), onEvent = {}, onAdd = {}, onKitClick = {}, onMove = {})
}

@Preview(showBackground = true)
@Composable
private fun CollectionErrorPreview() = NubmarkTheme {
    KitListScreen(false, KitListState.Failed, onEvent = {}, onAdd = {}, onKitClick = {}, onMove = {})
}
