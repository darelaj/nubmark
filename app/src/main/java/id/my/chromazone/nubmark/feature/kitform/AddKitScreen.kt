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
import androidx.compose.material3.Button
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
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun AddKitRoute(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: AddKitViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                AddKitEffect.SAVED -> currentOnSaved()
            }
        }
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
    Column(modifier.fillMaxSize().imePadding()) {
        AddKitHeader(state.wishlist, state.saving, onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (state.wishlist) {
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
                        label = if (state.wishlist) R.string.form_scale_optional else R.string.form_scale,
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
                            stringResource(R.string.status_backlog),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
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
            KitTextField(
                label = R.string.form_notes,
                value = state.notes,
                onChange = { onEvent(AddKitEvent.TextChanged(KitField.NOTES, it)) },
                enabled = !state.saving,
                singleLine = false,
            )
            if (state.saveFailed) FieldError(R.string.form_save_error)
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
                            state.wishlist -> R.string.form_save_wishlist
                            else -> R.string.form_save_collection
                        },
                    ),
                )
            }
            FieldLabel(R.string.form_required)
        }
    }
}

@Composable
private fun AddKitHeader(wishlist: Boolean, saving: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, enabled = !saving) {
            Icon(painterResource(R.drawable.ic_collection_back), stringResource(R.string.form_back))
        }
        Text(
            stringResource(if (wishlist) R.string.form_title_wishlist else R.string.form_title_collection),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
        )
        IconButton(onClick = onBack, enabled = !saving) {
            Icon(painterResource(R.drawable.ic_collection_close), stringResource(R.string.form_close))
        }
    }
}

@Composable
private fun PriceField(state: AddKitState, onEvent: (AddKitEvent) -> Unit, modifier: Modifier) {
    KitTextField(
        label = if (state.wishlist) R.string.form_target_price else R.string.form_paid_price,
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
