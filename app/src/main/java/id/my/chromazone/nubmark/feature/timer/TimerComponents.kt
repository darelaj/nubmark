package id.my.chromazone.nubmark.feature.timer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.NubmarkButton
import id.my.chromazone.nubmark.core.ui.NubmarkOutlinedButton
import id.my.chromazone.nubmark.core.ui.SectionTitle
import id.my.chromazone.nubmark.core.ui.formatBuildDuration
import id.my.chromazone.nubmark.domain.model.BuildSession
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.timer.ActiveTimer
import id.my.chromazone.nubmark.timer.TimerCommand
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

@Composable
internal fun TimerMiniPlayer(onOpen: (UUID) -> Unit, viewModel: TimerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active = (state as? TimerState.Ready)?.active ?: return
    Surface(
        onClick = { onOpen(active.timer.kitId) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.timer_title), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(active.timer.statusLabel()), style = MaterialTheme.typography.labelMedium)
            }
            Text(formatBuildDuration(active.durationMs), style = MaterialTheme.typography.titleMedium.tabular())
        }
    }
}

@Composable
internal fun KitTimerPanel(kit: Kit, enabled: Boolean, viewModel: TimerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val operation by viewModel.operation.collectAsStateWithLifecycle()
    TimerPanel(kit, state, operation, enabled, viewModel::retry) { viewModel.submit(kit.id, it) }
}

@Composable
private fun TimerPanel(
    kit: Kit,
    state: TimerState,
    operation: TimerOperation,
    enabled: Boolean,
    onRetry: () -> Unit,
    onCommand: (TimerCommand) -> Unit,
) {
    val active = (state as? TimerState.Ready)?.active
    if (kit.status != KitStatus.BUILDING && active?.timer?.kitId != kit.id) return
    val available = enabled && operation != TimerOperation.SAVING

    val inUse = active?.timer?.kitId == kit.id
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (inUse) colors.primaryContainer else colors.surface,
        contentColor = colors.onSurface,
        border = if (inUse) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.timer_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            when (state) {
                TimerState.Loading -> Text(stringResource(R.string.kit_list_loading), style = MaterialTheme.typography.bodyMedium)
                TimerState.Failed -> {
                    Text(stringResource(R.string.timer_load_failed), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.kit_list_retry)) }
                }
                is TimerState.Ready -> when {
                    active == null -> NubmarkButton(
                        stringResource(R.string.timer_start),
                        onClick = { onCommand(TimerCommand.Start) },
                        enabled = available,
                    )
                    active.timer.kitId != kit.id -> Text(
                        stringResource(R.string.timer_other_kit),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> {
                        Text(
                            formatBuildDuration(active.durationMs),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.displaySmall.tabular(),
                        )
                        ActiveTimerControls(kit, active.timer, available, onCommand)
                    }
                }
            }
            if (operation == TimerOperation.FAILED) {
                Text(
                    stringResource(R.string.timer_save_failed),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ActiveTimerControls(
    kit: Kit,
    timer: ActiveTimer,
    enabled: Boolean,
    onCommand: (TimerCommand) -> Unit,
) {
    var confirmStop by rememberSaveable(timer.id) { mutableStateOf(false) }
    var reviewOpen by rememberSaveable(timer.id) { mutableStateOf(false) }
    Text(
        stringResource(timer.statusLabel()),
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelLarge,
        color = with(MaterialTheme.colorScheme) { if (timer.anchor != null) primary else onSurfaceVariant },
    )
    when {
        timer.finish != null -> TextButton(onClick = { onCommand(TimerCommand.Stop) }, enabled = enabled) {
            Text(stringResource(R.string.kit_list_retry))
        }
        timer.needsReview -> {
            Text(stringResource(R.string.timer_review_detail), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { reviewOpen = true }, enabled = enabled) {
                Text(stringResource(R.string.timer_review))
            }
        }
        else -> FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
        ) {
            if (timer.anchor != null) {
                NubmarkButton(
                    stringResource(R.string.timer_pause),
                    onClick = { onCommand(TimerCommand.Pause) },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                )
            } else if (kit.status == KitStatus.BUILDING) {
                NubmarkButton(
                    stringResource(R.string.timer_resume),
                    onClick = { onCommand(TimerCommand.Resume) },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                )
            }
            NubmarkOutlinedButton(
                stringResource(R.string.timer_stop),
                onClick = { confirmStop = true },
                modifier = Modifier.weight(1f),
                enabled = enabled,
            )
        }
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(R.string.timer_stop_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    onCommand(TimerCommand.Stop)
                }) { Text(stringResource(R.string.timer_save_session)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) { Text(stringResource(R.string.form_cancel)) }
            },
        )
    }
    if (reviewOpen) {
        ReviewDurationDialog(
            timer.accumulatedMs,
            onDismiss = { reviewOpen = false },
            onReviewed = {
                reviewOpen = false
                onCommand(TimerCommand.Review(it))
            },
        )
    }
}

@Composable
private fun ReviewDurationDialog(durationMs: Long, onDismiss: () -> Unit, onReviewed: (Long) -> Unit) {
    var seconds by rememberSaveable { mutableStateOf((durationMs / 1_000).toString()) }
    val duration = seconds.toLongOrNull()?.takeIf { it in 0..Long.MAX_VALUE / 1_000 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_review)) },
        text = {
            OutlinedTextField(
                value = seconds,
                onValueChange = { seconds = it.filter(Char::isDigit).take(16) },
                label = { Text(stringResource(R.string.timer_duration_seconds)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { duration?.let { onReviewed(it * 1_000) } }, enabled = duration != null) {
                Text(stringResource(R.string.timer_accept_duration))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.form_cancel)) }
        },
    )
}

internal fun LazyListScope.buildSessions(sessions: List<BuildSession>) {
    item(key = "sessions-heading") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle(stringResource(R.string.timer_sessions))
            if (sessions.isEmpty()) {
                Text(
                    stringResource(R.string.timer_sessions_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    items(sessions, key = { "session-" + it.id }) { session ->
        val locale = LocalConfiguration.current.locales[0]
        val date = Instant.ofEpochMilli(session.startedAt).atZone(ZoneId.systemDefault())
        val started = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).format(date)
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(formatBuildDuration(session.durationMs), style = MaterialTheme.typography.titleMedium)
                Text(started, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                session.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** Equal-width digits, so a running timer does not shift sideways every second. */
private fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

private fun ActiveTimer.statusLabel(): Int = when {
    finish != null -> R.string.timer_saving
    needsReview -> R.string.timer_review
    anchor != null -> R.string.timer_running
    else -> R.string.timer_paused
}
