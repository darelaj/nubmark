package id.my.chromazone.nubmark.feature.kitdetail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.KitPhotoImage
import id.my.chromazone.nubmark.core.ui.NubmarkButton
import id.my.chromazone.nubmark.core.ui.alignTextButtonLabel
import id.my.chromazone.nubmark.domain.model.BuildLogEntry
import id.my.chromazone.nubmark.domain.model.KitPhoto
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

internal fun LazyListScope.buildJournal(
    entries: List<BuildLogEntry>,
    photos: Map<UUID?, List<KitPhoto>>,
    photoActionsEnabled: Boolean,
    onEvent: (JournalEvent) -> Unit,
    onPickPhoto: (UUID?) -> Unit,
    onOpenPhoto: (KitPhoto) -> Unit,
) {
    item(key = "journalActions") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NubmarkButton(stringResource(R.string.journal_add), onClick = { onEvent(JournalEvent.Add) })
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.journal_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    items(entries, key = { it.id.toString() }) { entry ->
        OutlinedCard(
            onClick = { onEvent(JournalEvent.Edit(entry)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    localizedDate(entry.date),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                entry.title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                Text(entry.body, style = MaterialTheme.typography.bodyMedium)
                val attachments = photos[entry.id].orEmpty()
                if (attachments.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        attachments.forEach { photo ->
                            KitPhotoImage(
                                relativePath = photo.thumbnailPath,
                                modifier = Modifier.size(56.dp).clickable { onOpenPhoto(photo) },
                                description = stringResource(R.string.photo_view, stringResource(photo.type.label())),
                            )
                        }
                    }
                }
                TextButton(
                    onClick = { onPickPhoto(entry.id) },
                    modifier = Modifier.alignTextButtonLabel(),
                    enabled = photoActionsEnabled,
                ) {
                    Text(stringResource(R.string.photo_attach))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalEditorDialog(editor: JournalEditor, onEvent: (JournalEvent) -> Unit) {
    var selectingDate by rememberSaveable(editor.entryId) { mutableStateOf(false) }
    var confirmingRemoval by rememberSaveable(editor.entryId) { mutableStateOf(false) }
    when {
        selectingDate -> {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = editor.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { selectingDate = false },
                confirmButton = {
                    TextButton(
                        enabled = state.selectedDateMillis != null,
                        onClick = {
                            state.selectedDateMillis?.let { date ->
                                onEvent(JournalEvent.ChangeDate(Instant.ofEpochMilli(date).atZone(ZoneOffset.UTC).toLocalDate()))
                            }
                            selectingDate = false
                        },
                    ) {
                        Text(stringResource(R.string.form_confirm_date))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { selectingDate = false }) {
                        Text(stringResource(R.string.form_cancel))
                    }
                },
            ) {
                DatePicker(state)
            }
        }
        confirmingRemoval -> AlertDialog(
            onDismissRequest = { confirmingRemoval = false },
            title = { Text(stringResource(R.string.journal_remove_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingRemoval = false
                    onEvent(JournalEvent.Remove)
                }) {
                    Text(stringResource(R.string.form_confirm_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRemoval = false }) {
                    Text(stringResource(R.string.form_cancel))
                }
            },
        )
        else -> AlertDialog(
            onDismissRequest = { onEvent(JournalEvent.Close) },
            title = {
                Text(stringResource(if (editor.entryId == null) R.string.journal_add else R.string.journal_edit))
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val title = stringResource(R.string.journal_title)
                    val body = stringResource(R.string.journal_body)
                    OutlinedTextField(
                        value = editor.title,
                        onValueChange = { onEvent(JournalEvent.ChangeTitle(it)) },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
                        label = { Text(title) },
                        enabled = !editor.saving,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = editor.body,
                        onValueChange = { onEvent(JournalEvent.ChangeBody(it)) },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = body },
                        label = { Text(body) },
                        enabled = !editor.saving,
                        minLines = 3,
                        maxLines = 6,
                    )
                    TextButton(onClick = { selectingDate = true }, enabled = !editor.saving) {
                        Text(stringResource(R.string.journal_date, localizedDate(editor.date)))
                    }
                    if (editor.failed) {
                        Text(
                            stringResource(R.string.journal_save_error),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (editor.entryId != null) {
                        TextButton(onClick = { confirmingRemoval = true }, enabled = !editor.saving) {
                            Text(stringResource(R.string.journal_remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onEvent(JournalEvent.Save) },
                    enabled = !editor.saving && editor.body.isNotBlank(),
                ) {
                    Text(stringResource(if (editor.saving) R.string.form_saving else R.string.journal_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(JournalEvent.Close) }, enabled = !editor.saving) {
                    Text(stringResource(R.string.form_cancel))
                }
            },
        )
    }
}

@Composable
private fun localizedDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(LocalConfiguration.current.locales[0]))
