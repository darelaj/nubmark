package id.my.chromazone.nubmark.feature.backup

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.localizedPurchaseDate
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme

private const val ZIP_MIME_TYPE = "application/zip"

@Composable
internal fun BackupRoute(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { viewModel.onEvent(BackupEvent.Export(it)) }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { viewModel.onEvent(BackupEvent.Import(it)) }
        }
    }
    BackHandler(enabled = state == BackupState.Working) { }
    BackupScreen(
        state = state,
        onBack = onBack,
        onExport = {
            try {
                exportFile.launch(localZipIntent(Intent.ACTION_CREATE_DOCUMENT).putExtra(Intent.EXTRA_TITLE, "nubmark-backup.zip"))
            } catch (_: ActivityNotFoundException) {
                viewModel.onEvent(BackupEvent.PickerUnavailable)
            }
        },
        onImport = {
            try {
                importFile.launch(localZipIntent(Intent.ACTION_OPEN_DOCUMENT))
            } catch (_: ActivityNotFoundException) {
                viewModel.onEvent(BackupEvent.PickerUnavailable)
            }
        },
        onEvent = viewModel::onEvent,
    )
}

private fun localZipIntent(action: String): Intent = Intent(action)
    .addCategory(Intent.CATEGORY_OPENABLE)
    .setType(ZIP_MIME_TYPE)
    .putExtra(Intent.EXTRA_LOCAL_ONLY, true)

@Composable
private fun BackupScreen(
    state: BackupState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onEvent: (BackupEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = state == BackupState.Working
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = !busy) {
                Icon(painterResource(R.drawable.ic_collection_back), stringResource(R.string.form_back))
            }
            Text(
                stringResource(R.string.backup_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.backup_description), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = onExport, enabled = !busy && state !is BackupState.Confirm,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.backup_export)) }
            OutlinedButton(
                onClick = onImport, enabled = !busy && state !is BackupState.Confirm,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.backup_import)) }
            when (state) {
                BackupState.Working -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    BackupMessage(R.string.backup_working)
                }
                BackupState.Exported -> BackupMessage(R.string.backup_exported)
                BackupState.Restored -> BackupMessage(R.string.backup_restored)
                is BackupState.Failed -> BackupMessage(state.reason.label(), error = true)
                BackupState.Ready, is BackupState.Confirm -> Unit
            }
        }
    }

    if (state is BackupState.Confirm) {
        val preview = state.preview
        AlertDialog(
            onDismissRequest = { onEvent(BackupEvent.CancelRestore) },
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.backup_confirm_description))
                    Text(stringResource(R.string.backup_exported_on, localizedPurchaseDate(preview.exportedAt)))
                    Text(pluralStringResource(R.plurals.backup_kit_records, preview.kits, preview.kits))
                    Text(pluralStringResource(R.plurals.backup_photo_records, preview.photos, preview.photos))
                    Text(pluralStringResource(R.plurals.backup_journal_records, preview.journalEntries, preview.journalEntries))
                    Text(pluralStringResource(R.plurals.backup_session_records, preview.completedSessions, preview.completedSessions))
                    if (state.activeTimer) BackupMessage(R.string.backup_active_timer, error = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onEvent(BackupEvent.ConfirmRestore) },
                    enabled = !state.activeTimer,
                ) {
                    Text(stringResource(R.string.backup_replace), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(BackupEvent.CancelRestore) }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
private fun BackupMessage(@StringRes label: Int, error: Boolean = false) {
    Text(
        stringResource(label),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@StringRes
private fun BackupFailure.label(): Int = when (this) {
    BackupFailure.INVALID_ARCHIVE -> R.string.backup_invalid
    BackupFailure.ACTIVE_TIMER -> R.string.backup_active_timer
    BackupFailure.MEDIA_CONFLICT -> R.string.backup_media_conflict
    BackupFailure.STORAGE -> R.string.backup_storage_error
}

@Preview(showBackground = true)
@Composable
private fun BackupPreview() = NubmarkTheme {
    BackupScreen(BackupState.Ready, {}, {}, {}, {})
}
