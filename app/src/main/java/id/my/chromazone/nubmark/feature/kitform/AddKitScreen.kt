package id.my.chromazone.nubmark.feature.kitform

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun AddKitRoute(
    onBack: () -> Unit,
    onSaved: (AddKitEffect) -> Unit,
    viewModel: AddKitViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { currentOnSaved(it) }
    }
    BackHandler(enabled = state.saving) {}
    AddKitScreen(state = state, onEvent = viewModel::onEvent, onBack = onBack)
}

@Composable
internal fun AddKitScreen(
    state: AddKitState,
    onEvent: (AddKitEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize().imePadding()) {
        AddKitHeader(
            title = when {
                state.movingToCollection -> R.string.wishlist_move
                state.editing -> R.string.form_title_edit
                state.wishlist -> R.string.form_title_wishlist
                else -> R.string.form_title_collection
            },
            saving = state.saving,
            onBack = onBack,
        )
        if (state.load != KitFormLoad.READY) {
            KitFormLoadMessage(state.load, onEvent)
            return@Column
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) content@{
            if (state.movingToCollection) {
                Text(state.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.wishlist_move_details),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PurchaseFields(state, onEvent)
                KitTextField(
                    label = R.string.form_shop,
                    value = state.shop,
                    onChange = { onEvent(AddKitEvent.TextChanged(KitField.SHOP, it)) },
                    enabled = !state.saving && state.amount != null,
                )
                KitFormSubmit(state, onEvent)
                return@content
            }
            if (state.wishlist && !state.editing) {
                FormNotice(R.drawable.ic_collection_heart, R.string.wishlist_intro_title, R.string.wishlist_intro_body)
            }
            if (state.nameError || state.gradeError || state.scaleError || state.amountError) {
                FormNotice(R.drawable.ic_collection_info, R.string.form_validation_title, R.string.form_validation_body)
            }

            KitTextField(
                label = R.string.form_name,
                placeholder = R.string.form_name_example,
                value = state.name,
                onChange = { onEvent(AddKitEvent.TextChanged(KitField.NAME, it)) },
                error = R.string.form_name_error.takeIf { state.nameError },
                enabled = !state.saving,
            )
            FormPair(
                first = { width ->
                    GradeField(state.grade, state.gradeError, !state.saving, { onEvent(AddKitEvent.GradeSelected(it)) }, width)
                },
                second = { width ->
                    KitTextField(
                        label = if (state.scaleRequired) R.string.form_scale else R.string.form_scale_optional,
                        placeholder = R.string.form_scale_example,
                        value = state.scale,
                        onChange = { onEvent(AddKitEvent.TextChanged(KitField.SCALE, it)) },
                        error = R.string.form_scale_error.takeIf { state.scaleError },
                        enabled = !state.saving,
                        modifier = width,
                    )
                },
            )
            KitTextField(
                label = R.string.form_series,
                value = state.series,
                onChange = { onEvent(AddKitEvent.TextChanged(KitField.SERIES, it)) },
                enabled = !state.saving,
            )
            if (state.wishlist) {
                PriceField(state, onEvent, Modifier.fillMaxWidth())
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel(R.string.form_status)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            stringResource(
                                when (state.status) {
                                    KitStatus.BACKLOG -> R.string.status_backlog
                                    KitStatus.BUILDING -> R.string.status_building
                                    KitStatus.COMPLETED -> R.string.status_completed
                                    KitStatus.WISHLIST -> R.string.tab_wishlist
                                },
                            ),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                PurchaseFields(state, onEvent)
                if (state.hasPurchase) FieldLabel(R.string.form_remove_purchase_hint)
            }
            KitTextField(
                label = R.string.form_notes,
                value = state.notes,
                onChange = { onEvent(AddKitEvent.TextChanged(KitField.NOTES, it)) },
                enabled = !state.saving,
                singleLine = false,
            )
            if (state.deleteFailed) FieldError(R.string.form_delete_error)
            KitFormSubmit(state, onEvent)
            FieldLabel(R.string.form_required)
            if (state.editing) {
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = !state.saving,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.form_delete_kit))
                }
            }
        }
    }
    if (confirmDelete && state.load == KitFormLoad.READY) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.form_delete_kit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.form_delete_prompt, state.name))
                    if (!state.wishlist) Text(stringResource(R.string.form_delete_expenses))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onEvent(AddKitEvent.Delete)
                }) {
                    Text(stringResource(R.string.form_confirm_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
private fun KitFormSubmit(state: AddKitState, onEvent: (AddKitEvent) -> Unit) {
    if (state.saveFailed) {
        FieldError(if (state.movingToCollection) R.string.wishlist_move_error else R.string.form_save_error)
    }
    Button(
        onClick = { onEvent(AddKitEvent.Save) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        enabled = !state.saving,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(
            stringResource(
                when {
                    state.saving -> R.string.form_saving
                    state.movingToCollection -> R.string.wishlist_confirm_move
                    state.editing -> R.string.form_save_edit
                    state.wishlist -> R.string.form_save_wishlist
                    else -> R.string.form_save_collection
                },
            ),
        )
    }
}

@Composable
private fun KitFormLoadMessage(load: KitFormLoad, onEvent: (AddKitEvent) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (load) {
            KitFormLoad.LOADING -> {
                val label = stringResource(R.string.kit_list_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = label })
            }
            KitFormLoad.FAILED -> {
                FieldError(R.string.form_load_error)
                TextButton(onClick = { onEvent(AddKitEvent.Retry) }) {
                    Text(stringResource(R.string.kit_list_retry))
                }
            }
            KitFormLoad.MISSING -> FieldError(R.string.form_kit_unavailable)
            KitFormLoad.READY -> Unit
        }
    }
}

@Composable
private fun AddKitHeader(@StringRes title: Int, saving: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, enabled = !saving) {
            Icon(painterResource(R.drawable.ic_collection_back), stringResource(R.string.form_back))
        }
        Text(
            stringResource(title),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
        )
        IconButton(onClick = onBack, enabled = !saving) {
            Icon(painterResource(R.drawable.ic_collection_close), stringResource(R.string.form_close))
        }
    }
}

@Composable
private fun PurchaseFields(state: AddKitState, onEvent: (AddKitEvent) -> Unit) {
    FormPair(
        first = { PriceField(state, onEvent, it) },
        second = { width ->
            PurchaseDateField(
                value = state.purchaseDate,
                enabled = !state.saving && state.amount != null,
                onSelected = { onEvent(AddKitEvent.DateSelected(it)) },
                modifier = width,
            )
        },
    )
}

@Composable
private fun PriceField(state: AddKitState, onEvent: (AddKitEvent) -> Unit, modifier: Modifier) {
    KitTextField(
        label = if (state.wishlist && !state.movingToCollection) R.string.form_target_price else R.string.form_paid_price,
        placeholder = R.string.form_price_example,
        value = state.price,
        onChange = { onEvent(AddKitEvent.TextChanged(KitField.PRICE, it)) },
        error = R.string.form_price_error.takeIf { state.amountError },
        enabled = !state.saving,
        keyboardType = KeyboardType.Number,
        modifier = modifier,
    )
}

@Composable
private fun KitTextField(
    @StringRes label: Int,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes placeholder: Int? = null,
    @StringRes error: Int? = null,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val labelText = stringResource(label)
        FieldLabel(label)
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = labelText },
            placeholder = placeholder?.let { { Text(stringResource(it)) } },
            isError = error != null,
            enabled = enabled,
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = MaterialTheme.shapes.small,
            colors = formFieldColors(),
            textStyle = MaterialTheme.typography.bodyMedium,
        )
        error?.let { FieldError(it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GradeField(
    grade: KitGrade?,
    error: Boolean,
    enabled: Boolean,
    onGrade: (KitGrade) -> Unit,
    modifier: Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.form_grade)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(R.string.form_grade)
        ExposedDropdownMenuBox(expanded = expanded && enabled, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = grade?.name.orEmpty(),
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
                    .semantics { contentDescription = label },
                placeholder = { Text(stringResource(R.string.form_select_grade)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                singleLine = true,
                isError = error,
                shape = MaterialTheme.shapes.small,
                colors = formFieldColors(),
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            ExposedDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                KitGrade.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.name) },
                        onClick = {
                            onGrade(option)
                            expanded = false
                        },
                    )
                }
            }
        }
        if (error) FieldError(R.string.form_grade_error)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseDateField(
    value: Long?,
    enabled: Boolean,
    onSelected: (Long?) -> Unit,
    modifier: Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(R.string.form_date)
        TextButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = MaterialTheme.shapes.small,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            val date = value?.let {
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(locale)
                    .withZone(ZoneOffset.UTC)
                    .format(Instant.ofEpochMilli(it))
            }
            Text(date ?: stringResource(R.string.form_select_date))
        }
    }
    if (open && enabled) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = value)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = { onSelected(picker.selectedDateMillis); open = false }) {
                    Text(stringResource(R.string.form_confirm_date))
                }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.form_cancel)) }
            },
        ) {
            DatePicker(state = picker, showModeToggle = true)
        }
    }
}

@Composable
private fun FormNotice(icon: Int, @StringRes title: Int, @StringRes body: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), contentDescription = null)
                Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
            }
            Text(
                stringResource(body),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun FieldLabel(@StringRes label: Int) {
    Text(
        stringResource(label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun FieldError(@StringRes error: Int) {
    Text(
        stringResource(error),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun formFieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun FormPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AddKitPreview() = NubmarkTheme {
    AddKitScreen(AddKitState(wishlist = false), onEvent = {}, onBack = {})
}

@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun AddKitValidationPreview() = NubmarkTheme {
    AddKitScreen(AddKitState(wishlist = false, showErrors = true), onEvent = {}, onBack = {})
}

@Preview(showBackground = true)
@Composable
private fun EditKitPreview() = NubmarkTheme {
    AddKitScreen(
        AddKitState(wishlist = false, editing = true, name = "Zaku II", grade = KitGrade.HG, scale = "1/144"),
        onEvent = {},
        onBack = {},
    )
}

@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun WishlistPurchasePreview() = NubmarkTheme {
    AddKitScreen(
        AddKitState(wishlist = true, movingToCollection = true, name = "Zaku II"),
        onEvent = {},
        onBack = {},
    )
}
