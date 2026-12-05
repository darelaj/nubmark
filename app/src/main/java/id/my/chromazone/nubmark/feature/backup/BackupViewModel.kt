package id.my.chromazone.nubmark.feature.backup

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.my.chromazone.nubmark.domain.repository.BackupException
import id.my.chromazone.nubmark.domain.repository.BackupFailure
import id.my.chromazone.nubmark.domain.repository.BackupPreview
import id.my.chromazone.nubmark.domain.usecase.LocalBackupUseCases
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface BackupState {
    data object Ready : BackupState
    data object Working : BackupState
    data object Exported : BackupState
    data object Restored : BackupState
    data class Failed(val reason: BackupFailure) : BackupState
    data class Confirm(val preview: BackupPreview, val activeTimer: Boolean = false) : BackupState
}

internal sealed interface BackupEvent {
    data class Export(val uri: Uri) : BackupEvent
    data class Import(val uri: Uri) : BackupEvent
    data object ConfirmRestore : BackupEvent
    data object CancelRestore : BackupEvent
    data object PickerUnavailable : BackupEvent
}

@HiltViewModel
internal class BackupViewModel @Inject constructor(
    private val backup: LocalBackupUseCases,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val mutableState = MutableStateFlow<BackupState>(BackupState.Ready)
    val state = mutableState.asStateFlow()

    fun onEvent(event: BackupEvent) {
        if (state.value == BackupState.Working) return
        when (event) {
            is BackupEvent.Export -> runOperation {
                backup.export {
                    context.contentResolver.openOutputStream(event.uri, "wt")
                        ?: throw IOException("Could not open the selected destination.")
                }
                BackupState.Exported
            }
            is BackupEvent.Import -> runOperation {
                BackupState.Confirm(backup.prepare {
                    context.contentResolver.openInputStream(event.uri)
                        ?: throw IOException("Could not open the selected archive.")
                })
            }
            BackupEvent.ConfirmRestore -> {
                val preview = (state.value as? BackupState.Confirm)?.preview ?: return
                runOperation {
                    try {
                        backup.replace(preview.id)
                        BackupState.Restored
                    } catch (exception: BackupException) {
                        if (exception.failure != BackupFailure.ACTIVE_TIMER) throw exception
                        BackupState.Confirm(preview, activeTimer = true)
                    }
                }
            }
            BackupEvent.CancelRestore -> {
                val preview = (state.value as? BackupState.Confirm)?.preview ?: return
                runOperation {
                    backup.discard(preview.id)
                    BackupState.Ready
                }
            }
            BackupEvent.PickerUnavailable -> mutableState.value = BackupState.Failed(BackupFailure.STORAGE)
        }
    }

    private fun runOperation(action: suspend () -> BackupState) {
        mutableState.value = BackupState.Working
        viewModelScope.launch {
            mutableState.value = try {
                action()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: BackupException) {
                BackupState.Failed(exception.failure)
            } catch (_: Exception) {
                BackupState.Failed(BackupFailure.STORAGE)
            }
        }
    }
}
