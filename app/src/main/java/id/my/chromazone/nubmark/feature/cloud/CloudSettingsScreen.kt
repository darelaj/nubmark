package id.my.chromazone.nubmark.feature.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.data.sync.CloudConflict
import id.my.chromazone.nubmark.data.sync.CloudConflictChoice
import id.my.chromazone.nubmark.data.sync.CloudConflictResult
import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
import id.my.chromazone.nubmark.domain.cloud.CloudAccountState
import id.my.chromazone.nubmark.domain.cloud.CloudPhotoQueue

@Composable
internal fun CloudSettingsRoute(
    onBack: () -> Unit,
    viewModel: CloudSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CloudSettingsScreen(state, onBack, viewModel::onEvent)
}

@Composable
internal fun CloudSettingsScreen(
    state: CloudSettingsState,
    onBack: () -> Unit,
    onEvent: (CloudSettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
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
                stringResource(R.string.cloud_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.issue?.let { issue ->
                Text(stringResource(issue.label()), color = MaterialTheme.colorScheme.error)
            }
            when (val account = state.account) {
                CloudAccountState.Unavailable -> Text(stringResource(R.string.cloud_unavailable))
                CloudAccountState.Guest -> GuestAccount(state.busy, onBack, onEvent)
                is CloudAccountState.SignedIn -> {
                    ConnectedAccount(account, state.busy, onEvent)
                    if (account.uploadAllowed) {
                        state.photoQueue?.let { PhotoQueueStatus(it) }
                        ConflictControls(state, onEvent)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuestAccount(
    busy: Boolean,
    onBack: () -> Unit,
    onEvent: (CloudSettingsEvent) -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Text(stringResource(R.string.cloud_guest_description))
    OutlinedTextField(
        email, { email = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.cloud_email)) },
        singleLine = true, enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    OutlinedTextField(
        password, { password = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.cloud_password)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true, enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    val canSubmit = !busy && email.isNotBlank() && password.isNotEmpty()
    Button(
        onClick = { onEvent(CloudSettingsEvent.SignIn(email, password)) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = canSubmit,
    ) { Text(stringResource(R.string.cloud_sign_in)) }
    OutlinedButton(
        onClick = { onEvent(CloudSettingsEvent.Register(email, password)) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = canSubmit && password.length >= 15,
    ) { Text(stringResource(R.string.cloud_register)) }
    Text(stringResource(R.string.cloud_registration_password_hint), style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.cloud_continue_offline))
    }
}

@Composable
private fun ConnectedAccount(
    account: CloudAccountState.SignedIn,
    busy: Boolean,
    onEvent: (CloudSettingsEvent) -> Unit,
) {
    var confirmUpload by remember { mutableStateOf(false) }
    Text(stringResource(R.string.cloud_signed_in_as, account.email))
    Text(
        stringResource(
            if (account.uploadAllowed) R.string.cloud_consent_saved else R.string.cloud_consent_required,
        ),
    )
    if (account.uploadAllowed) {
        OutlinedButton(
            onClick = { onEvent(CloudSettingsEvent.SetConsent(false)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy,
        ) { Text(stringResource(R.string.cloud_pause_upload)) }
    } else {
        Button(
            onClick = { confirmUpload = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy,
        ) { Text(stringResource(R.string.cloud_review_upload)) }
    }
    TextButton(
        onClick = { onEvent(CloudSettingsEvent.SignOut) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy,
    ) { Text(stringResource(R.string.cloud_sign_out)) }
    if (confirmUpload) {
        AlertDialog(
            onDismissRequest = { confirmUpload = false },
            title = { Text(stringResource(R.string.cloud_confirm_title)) },
            text = { Text(stringResource(R.string.cloud_confirm_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUpload = false
                        onEvent(CloudSettingsEvent.SetConsent(true))
                    },
                ) { Text(stringResource(R.string.cloud_confirm_upload)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUpload = false }) { Text(stringResource(R.string.cloud_cancel)) }
            },
        )
    }
}

@Composable
private fun PhotoQueueStatus(queue: CloudPhotoQueue) {
    Text(
        stringResource(R.string.cloud_photo_queue_title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    if (queue.outgoing == 0 && queue.incoming == 0) {
        Text(stringResource(R.string.cloud_photo_queue_empty))
    }
    if (queue.outgoing > 0) {
        Text(pluralStringResource(R.plurals.cloud_photo_queue_outgoing, queue.outgoing, queue.outgoing))
    }
    if (queue.incoming > 0) {
        Text(pluralStringResource(R.plurals.cloud_photo_queue_incoming, queue.incoming, queue.incoming))
    }
}

@Composable
private fun ConflictControls(state: CloudSettingsState, onEvent: (CloudSettingsEvent) -> Unit) {
    var selected by remember { mutableStateOf<CloudConflict?>(null) }
    state.conflictResult?.let { result ->
        Text(
            stringResource(
                when (result) {
                    CloudConflictResult.RESOLVED -> R.string.cloud_conflict_resolved
                    CloudConflictResult.UPDATED -> R.string.cloud_conflict_changed
                    CloudConflictResult.HAS_CHILD_EDITS -> R.string.cloud_conflict_children
                    CloudConflictResult.INCOMPATIBLE -> R.string.cloud_conflict_incompatible
                },
            ),
        )
    }
    if (state.conflicts.isNotEmpty()) {
        Text(
            stringResource(R.string.cloud_conflicts_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
    }
    for (conflict in state.conflicts) {
        OutlinedCard(
            onClick = { selected = conflict },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !state.busy,
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(conflictTitle(conflict), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(conflictDescription(conflict)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val conflict = selected?.takeIf { it in state.conflicts } ?: return
    AlertDialog(
        onDismissRequest = { selected = null },
        title = { Text(conflictTitle(conflict)) },
        text = { Text(stringResource(reviewDescription(conflict))) },
        confirmButton = {
            if (conflict.remoteRevision != null) {
                TextButton(onClick = {
                    selected = null
                    onEvent(CloudSettingsEvent.Resolve(conflict, CloudConflictChoice.USE_CLOUD))
                }) { Text(stringResource(R.string.cloud_conflict_use_cloud)) }
            }
        },
        dismissButton = {
            if (conflict.remoteRevision != null || conflict.changedSinceRejection) {
                TextButton(onClick = {
                    selected = null
                    onEvent(CloudSettingsEvent.Resolve(conflict, CloudConflictChoice.KEEP_DEVICE))
                }) {
                    Text(stringResource(
                        if (conflict.remoteRevision == null) R.string.cloud_conflict_retry_edit
                        else R.string.cloud_conflict_keep_device,
                    ))
                }
            } else {
                TextButton(onClick = { selected = null }) { Text(stringResource(R.string.cloud_cancel)) }
            }
        },
    )
}

@Composable
private fun conflictTitle(conflict: CloudConflict): String {
    val category = stringResource(
        when (conflict.entity) {
            "kit" -> R.string.kit_detail_title
            "buildStage" -> R.string.build_stages_title
            "buildLogEntry" -> R.string.kit_detail_journal
            "buildSession" -> R.string.statistics_sessions
            "expense" -> R.string.cloud_conflict_expense
            "kitPhoto" -> R.string.kit_detail_photos
            else -> R.string.cloud_conflicts_title
        },
    )
    return conflict.name ?: stringResource(R.string.cloud_conflict_record, category, conflict.recordId.take(8))
}

private fun conflictDescription(conflict: CloudConflict): Int = when {
    conflict.remoteRevision == null -> R.string.cloud_conflict_rejected
    conflict.deletedInCloud -> R.string.cloud_conflict_deleted
    else -> R.string.cloud_conflict_edit
}

private fun reviewDescription(conflict: CloudConflict): Int = when {
    conflict.remoteRevision == null -> R.string.cloud_conflict_review_rejected
    conflict.deletedInCloud -> R.string.cloud_conflict_review_deleted
    conflict.entity == "kitPhoto" && conflict.keepsLocalCopy -> R.string.cloud_conflict_review_photo
    conflict.keepsLocalCopy -> R.string.cloud_conflict_review_local_copy
    else -> R.string.cloud_conflict_review_edit
}

private fun CloudAccountIssue.label(): Int = when (this) {
    CloudAccountIssue.UNAVAILABLE -> R.string.cloud_unavailable
    CloudAccountIssue.INVALID_INPUT -> R.string.cloud_invalid_input
    CloudAccountIssue.REJECTED -> R.string.cloud_rejected
    CloudAccountIssue.ALREADY_REGISTERED -> R.string.cloud_already_registered
    CloudAccountIssue.RATE_LIMITED -> R.string.cloud_rate_limited
    CloudAccountIssue.CONNECTION -> R.string.cloud_connection_failed
    CloudAccountIssue.STORAGE -> R.string.cloud_storage_failed
}
