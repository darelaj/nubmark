package id.my.chromazone.nubmark.feature.collection

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.ui.theme.NubmarkGreen
import id.my.chromazone.nubmark.ui.theme.NubmarkGreenTint
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.text.NumberFormat

private val ownedStatuses = listOf(KitStatus.BACKLOG, KitStatus.BUILDING, KitStatus.COMPLETED)

@Composable
internal fun KitListRoute(
    wishlist: Boolean,
    onAdd: () -> Unit,
    onEdit: (Kit) -> Unit,
    onMove: (Kit) -> Unit = {},
    viewModel: KitListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    KitListScreen(wishlist, state, viewModel::onEvent, onAdd, onEdit, onMove)
}

@Composable
internal fun KitListScreen(
    wishlist: Boolean,
    state: KitListState,
    onEvent: (KitListEvent) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Kit) -> Unit,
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
            is KitListState.Ready -> ReadyKitList(wishlist, state, onEvent, onAdd, onEdit, onMove)
        }
    }
}

@Composable
private fun ReadyKitList(
    wishlist: Boolean,
    state: KitListState.Ready,
    onEvent: (KitListEvent) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Kit) -> Unit,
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
                        WishlistCard(kit, onEdit = { onEdit(kit) }, onMove = { onMove(kit) })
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
                        CollectionCard(kit, onEdit = { onEdit(kit) })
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
private fun CollectionCard(kit: Kit, onEdit: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitPlaceholder(Modifier.fillMaxWidth().height(100.dp))
            Text(kit.name, style = MaterialTheme.typography.titleMedium)
            KitMetadata(kit)
            KitStatusBadge(kit.status)
            EditKitButton(kit, onEdit)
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
                    val formatted = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(target)
                    Text(
                        stringResource(R.string.kit_target_amount, formatted),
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

@Composable
private fun KitMetadata(kit: Kit) {
    val grade = kit.grade.name
    val metadata = kit.scale?.let { stringResource(R.string.kit_grade_scale, grade, it) } ?: grade
    Text(metadata, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun KitPlaceholder(modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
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
private fun KitStatusBadge(status: KitStatus) {
    val colors = MaterialTheme.colorScheme
    val (background, content) = when (status) {
        KitStatus.BUILDING -> colors.primaryContainer to colors.primary
        KitStatus.COMPLETED -> NubmarkGreenTint to NubmarkGreen
        else -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = background, contentColor = content) {
        Text(
            stringResource(status.label()),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ListMessage(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes detail: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(76.dp))
        Surface(
            modifier = Modifier.size(96.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onAction,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(stringResource(action))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@StringRes
private fun KitStatus.label(): Int = when (this) {
    KitStatus.BACKLOG -> R.string.status_backlog
    KitStatus.BUILDING -> R.string.status_building
    KitStatus.COMPLETED -> R.string.status_completed
    KitStatus.WISHLIST -> R.string.tab_wishlist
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
    KitListScreen(false, KitListState.Ready(empty, empty, ListFilters()), onEvent = {}, onAdd = {}, onEdit = {}, onMove = {})
}

@Preview(showBackground = true)
@Composable
private fun CollectionErrorPreview() = NubmarkTheme {
    KitListScreen(false, KitListState.Failed, onEvent = {}, onAdd = {}, onEdit = {}, onMove = {})
}
