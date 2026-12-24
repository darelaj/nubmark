package id.my.chromazone.nubmark.feature.kitdetail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.BuildProgressIndicator
import id.my.chromazone.nubmark.core.ui.NubmarkButton
import id.my.chromazone.nubmark.core.ui.NubmarkOutlinedButton
import id.my.chromazone.nubmark.core.ui.SectionTitle
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.BuildStage
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import id.my.chromazone.nubmark.domain.usecase.MAX_STAGE_NAME_LENGTH

@Composable
internal fun BuildStatusActions(
    kit: Kit,
    enabled: Boolean,
    onEvent: (KitDetailEvent) -> Unit,
    onShareCard: () -> Unit,
) {
    var confirm by rememberSaveable { mutableStateOf<BuildTransition?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (kit.status) {
            KitStatus.BACKLOG -> NubmarkButton(
                stringResource(if (kit.startedAt == null) R.string.build_start else R.string.build_resume),
                onClick = { onEvent(KitDetailEvent.ChangeStatus(BuildTransition.START)) },
                enabled = enabled,
            )
            KitStatus.BUILDING -> {
                // Outlined, because the timer below holds the main action of an active build.
                NubmarkOutlinedButton(
                    stringResource(R.string.build_complete),
                    onClick = { confirm = BuildTransition.COMPLETE },
                    enabled = enabled,
                )
                TextButton(
                    onClick = { confirm = BuildTransition.PAUSE },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = enabled,
                ) {
                    Text(stringResource(R.string.build_pause))
                }
            }
            KitStatus.COMPLETED -> {
                NubmarkButton(stringResource(R.string.build_card_share), onClick = onShareCard)
                NubmarkOutlinedButton(
                    stringResource(R.string.build_reopen),
                    onClick = { confirm = BuildTransition.REOPEN },
                    enabled = enabled,
                )
            }
            KitStatus.WISHLIST -> Unit
        }
    }
    confirm?.let { transition ->
        val label = when (transition) {
            BuildTransition.START -> R.string.build_start
            BuildTransition.PAUSE -> R.string.build_pause
            BuildTransition.COMPLETE -> R.string.build_complete
            BuildTransition.REOPEN -> R.string.build_reopen
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(label)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    onEvent(KitDetailEvent.ChangeStatus(transition))
                }) { Text(stringResource(label)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
internal fun CompleteBuildOffer(enabled: Boolean, onEvent: (KitDetailEvent) -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.build_offer_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.build_offer_detail), style = MaterialTheme.typography.bodyMedium)
            NubmarkButton(stringResource(R.string.build_offer_action), onClick = { confirm = true }, enabled = enabled)
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.build_complete)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onEvent(KitDetailEvent.ChangeStatus(BuildTransition.COMPLETE))
                }) { Text(stringResource(R.string.build_complete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
internal fun BuildChecklist(
    stages: List<BuildStage>,
    progress: BuildProgress,
    editable: Boolean,
    enabled: Boolean,
    onEvent: (KitDetailEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.build_stages_title))
        if (stages.isEmpty()) {
            Text(stringResource(R.string.build_stages_empty), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Text(
            pluralStringResource(
                R.plurals.build_stage_progress,
                progress.applicable,
                progress.done,
                progress.applicable,
                progress.percent,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        BuildProgressIndicator(progress)

        OutlinedCard(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            stages.forEachIndexed { index, stage ->
                key(stage.id) {
                    if (index > 0) HorizontalDivider()
                    StageRow(
                        stage = stage,
                        editable = editable,
                        enabled = enabled,
                        canMoveUp = index > 0,
                        canMoveDown = index < stages.lastIndex,
                        onEvent = onEvent,
                    )
                }
            }
        }
    }
}

@Composable
private fun StageRow(
    stage: BuildStage,
    editable: Boolean,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEvent: (KitDetailEvent) -> Unit,
) {
    val label = stage.name ?: stringResource(stage.template.label())
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var rename by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = stage.state == StageState.DONE,
            onCheckedChange = { done ->
                val state = if (done) StageState.DONE else StageState.TODO
                onEvent(KitDetailEvent.ChangeStageState(stage.id, state))
            },
            enabled = editable && enabled && stage.state != StageState.SKIPPED,
            modifier = Modifier.semantics { contentDescription = label },
        )
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = with(MaterialTheme.colorScheme) {
                    if (stage.state == StageState.TODO) onSurface else onSurfaceVariant
                },
            )
            if (stage.state == StageState.SKIPPED) {
                Text(
                    stringResource(R.string.build_stage_skipped),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (editable) {
            Box {
                IconButton(onClick = { showOptions = true }, enabled = enabled) {
                    Icon(
                        painterResource(R.drawable.ic_stage_options),
                        stringResource(R.string.build_stage_options, label),
                    )
                }
                DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                    val skipped = stage.state == StageState.SKIPPED
                    StageOption(if (skipped) R.string.build_stage_include else R.string.build_stage_skip) {
                        showOptions = false
                        val state = if (skipped) StageState.TODO else StageState.SKIPPED
                        onEvent(KitDetailEvent.ChangeStageState(stage.id, state))
                    }
                    StageOption(R.string.build_stage_rename) {
                        showOptions = false
                        rename = true
                    }
                    StageOption(R.string.build_stage_move_up, enabled = canMoveUp) {
                        showOptions = false
                        onEvent(KitDetailEvent.MoveStage(stage.id, StageDirection.UP))
                    }
                    StageOption(R.string.build_stage_move_down, enabled = canMoveDown) {
                        showOptions = false
                        onEvent(KitDetailEvent.MoveStage(stage.id, StageDirection.DOWN))
                    }
                    StageOption(R.string.build_stage_remove) {
                        showOptions = false
                        remove = true
                    }
                }
            }
        }
    }

    if (rename) {
        RenameStageDialog(stage, onDismiss = { rename = false }) { name ->
            rename = false
            onEvent(KitDetailEvent.RenameStage(stage.id, name))
        }
    }
    if (remove) {
        AlertDialog(
            onDismissRequest = { remove = false },
            title = { Text(stringResource(R.string.build_stage_remove_named, label)) },
            confirmButton = {
                TextButton(onClick = {
                    remove = false
                    onEvent(KitDetailEvent.RemoveStage(stage.id))
                }) { Text(stringResource(R.string.form_confirm_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { remove = false }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
}

@Composable
private fun StageOption(@StringRes label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, enabled = enabled, onClick = onClick)
}

@Composable
private fun RenameStageDialog(stage: BuildStage, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(stage.name.orEmpty()) }
    val valid = name.trim().length <= MAX_STAGE_NAME_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.build_stage_rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.build_stage_name)) },
                placeholder = { Text(stringResource(stage.template.label())) },
                supportingText = {
                    Text(
                        if (valid) stringResource(R.string.build_stage_default_name)
                        else stringResource(R.string.build_stage_name_limit, MAX_STAGE_NAME_LENGTH),
                    )
                },
                isError = !valid,
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = valid) {
                Text(stringResource(R.string.form_save_edit))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.form_cancel)) }
        },
    )
}

@StringRes
private fun StageTemplate.label() = when (this) {
    StageTemplate.UNBOXING -> R.string.build_stage_unboxing
    StageTemplate.FRAME -> R.string.build_stage_frame
    StageTemplate.ARMOR -> R.string.build_stage_armor
    StageTemplate.WEAPONS -> R.string.build_stage_weapons
    StageTemplate.DETAILING -> R.string.build_stage_detailing
    StageTemplate.FINISH -> R.string.build_stage_finish
    StageTemplate.FINAL_PHOTOS -> R.string.build_stage_photos
}
