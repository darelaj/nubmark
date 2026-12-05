package id.my.chromazone.nubmark.feature.expenses

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.ListMessage
import id.my.chromazone.nubmark.core.ui.PurchaseDateField
import id.my.chromazone.nubmark.core.ui.formatRupiah
import id.my.chromazone.nubmark.core.ui.localizedPurchaseDate
import id.my.chromazone.nubmark.domain.model.Expense
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.usecase.ExpenseLedger
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.math.BigInteger
import java.util.UUID

@Composable
internal fun ExpenseRoute(
    onBack: () -> Unit,
    onEditKit: (UUID) -> Unit,
    viewModel: ExpenseViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val removeFailed by viewModel.removeFailed.collectAsStateWithLifecycle()
    ExpenseScreen(state, editor, removeFailed, onBack, onEditKit, viewModel::onEvent)
}

@Composable
private fun ExpenseScreen(
    state: ExpenseState,
    editor: ExpenseEditor?,
    removeFailed: Boolean,
    onBack: () -> Unit,
    onEditKit: (UUID) -> Unit,
    onEvent: (ExpenseEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var removing by remember { mutableStateOf<Expense?>(null) }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_collection_back), stringResource(R.string.form_back))
            }
            Text(
                stringResource(R.string.expense_title),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            if (state is ExpenseState.Ready && state.ledger.entries.isNotEmpty()) {
                IconButton(onClick = { onEvent(ExpenseEvent.Add) }) {
                    Icon(painterResource(R.drawable.ic_collection_plus), stringResource(R.string.expense_add))
                }
            }
        }
        when (state) {
            ExpenseState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val label = stringResource(R.string.kit_list_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = label })
            }
            ExpenseState.Failed -> ListMessage(
                R.drawable.ic_collection_info, R.string.kit_list_error_title, R.string.expense_load_failed,
                R.string.kit_list_retry, onAction = { onEvent(ExpenseEvent.Retry) },
            )
            ExpenseState.Missing -> ListMessage(
                R.drawable.ic_collection_box, R.string.kit_detail_missing_title, R.string.kit_detail_missing_body,
                R.string.form_back, onAction = onBack,
            )
            is ExpenseState.Ready -> if (state.ledger.entries.isEmpty()) {
                ListMessage(
                    R.drawable.ic_collection_box, R.string.expense_empty, R.string.expense_empty_detail,
                    R.string.expense_add, onAction = { onEvent(ExpenseEvent.Add) },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "total") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.kitName?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                                Text(stringResource(R.string.expense_total), style = MaterialTheme.typography.bodyMedium)
                                Text(formatRupiah(state.ledger.total), style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                    if (removeFailed) {
                        item(key = "remove-failed") { ExpenseError(R.string.expense_remove_failed) }
                    }
                    items(state.ledger.entries, key = { it.id.toString() }) { entry ->
                        ExpenseRow(
                            entry,
                            showKit = state.kitName == null,
                            onEdit = {
                                val linkedKit = entry.kitId
                                if (entry.category == ExpenseCategory.KIT && linkedKit != null) onEditKit(linkedKit)
                                else onEvent(ExpenseEvent.Edit(entry))
                            },
                            onRemove = { removing = entry },
                        )
                    }
                }
            }
        }
    }
    editor?.let { ExpenseEditorDialog(it, onEvent) }
    removing?.let { entry ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.expense_remove_title)) },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    onEvent(ExpenseEvent.Remove(entry))
                }) { Text(stringResource(R.string.form_confirm_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
private fun ExpenseRow(entry: Expense, showKit: Boolean, onEdit: () -> Unit, onRemove: () -> Unit) {
    val linkedPurchase = entry.category == ExpenseCategory.KIT && entry.kitId != null
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(entry.category.label()), style = MaterialTheme.typography.titleMedium)
            Text(formatRupiah(BigInteger.valueOf(entry.amount)), style = MaterialTheme.typography.titleLarge)
            Text(localizedPurchaseDate(entry.date), style = MaterialTheme.typography.bodySmall)
            if (showKit) entry.kitName?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            entry.shop?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            entry.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (linkedPurchase || entry.category != ExpenseCategory.KIT) {
                    TextButton(onClick = onEdit) {
                        Text(stringResource(if (linkedPurchase) R.string.expense_edit_purchase else R.string.expense_edit))
                    }
                }
                if (!linkedPurchase) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.expense_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpenseEditorDialog(editor: ExpenseEditor, onEvent: (ExpenseEvent) -> Unit) {
    val enabled = !editor.saving
    val validAmount = editor.amount.toLongOrNull()?.let { it > 0 } == true
    val amountLabel = stringResource(R.string.expense_amount)
    val shopLabel = stringResource(R.string.expense_shop)
    AlertDialog(
        onDismissRequest = { onEvent(ExpenseEvent.CloseEditor) },
        title = { Text(stringResource(if (editor.existing == null) R.string.expense_add else R.string.expense_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpenseCategory.entries.filter { it != ExpenseCategory.KIT }.forEach { category ->
                        FilterChip(
                            selected = category == editor.category,
                            onClick = { onEvent(ExpenseEvent.Category(category)) },
                            enabled = enabled,
                            label = { Text(stringResource(category.label())) },
                        )
                    }
                }
                OutlinedTextField(
                    value = editor.amount,
                    onValueChange = { onEvent(ExpenseEvent.Amount(it)) },
                    label = { Text(amountLabel) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = amountLabel },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = enabled,
                    singleLine = true,
                    isError = !validAmount && editor.amount.isNotEmpty(),
                )
                PurchaseDateField(
                    value = editor.date,
                    enabled = enabled,
                    onSelected = { date -> date?.let { onEvent(ExpenseEvent.Date(it)) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editor.shop,
                    onValueChange = { onEvent(ExpenseEvent.Shop(it)) },
                    label = { Text(shopLabel) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = shopLabel },
                    enabled = enabled,
                    singleLine = true,
                )
                OutlinedTextField(
                    value = editor.note,
                    onValueChange = { onEvent(ExpenseEvent.Note(it)) },
                    label = { Text(stringResource(R.string.expense_note)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    minLines = 2,
                )
                if (editor.failed) ExpenseError(R.string.expense_save_failed)
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(ExpenseEvent.Save) }, enabled = enabled && validAmount) {
                Text(stringResource(if (enabled) R.string.expense_save else R.string.form_saving))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(ExpenseEvent.CloseEditor) }, enabled = enabled) {
                Text(stringResource(R.string.form_cancel))
            }
        },
    )
}

@Composable
private fun ExpenseError(@StringRes message: Int) {
    Text(
        stringResource(message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@StringRes
private fun ExpenseCategory.label(): Int = when (this) {
    ExpenseCategory.KIT -> R.string.expense_category_kit
    ExpenseCategory.PAINT -> R.string.expense_category_paint
    ExpenseCategory.TOOL -> R.string.expense_category_tool
    ExpenseCategory.OTHER -> R.string.expense_category_other
}

@Preview(showBackground = true)
@Composable
private fun EmptyExpensePreview() = NubmarkTheme {
    ExpenseScreen(ExpenseState.Ready(null, ExpenseLedger(emptyList())), null, false, {}, {}, {})
}
