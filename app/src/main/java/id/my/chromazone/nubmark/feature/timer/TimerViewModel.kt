package id.my.chromazone.nubmark.feature.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.timer.BuildTimer
import id.my.chromazone.nubmark.timer.TimerCommand
import id.my.chromazone.nubmark.timer.TimerDisplay
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface TimerState {
    data object Loading : TimerState
    data object Failed : TimerState
    data class Ready(val active: TimerDisplay?) : TimerState
}

internal enum class TimerOperation { IDLE, SAVING, FAILED }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class TimerViewModel @Inject constructor(private val timer: BuildTimer) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val mutableOperation = MutableStateFlow(TimerOperation.IDLE)
    val operation = mutableOperation.asStateFlow()
    val state = reload.flatMapLatest {
        timer.display.map<TimerDisplay?, TimerState> { TimerState.Ready(it) }
            .onStart { emit(TimerState.Loading) }
            .catch { emit(TimerState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimerState.Loading)

    fun retry() = reload.update { it + 1 }

    fun submit(kitId: UUID, command: TimerCommand) {
        if (!mutableOperation.compareAndSet(TimerOperation.IDLE, TimerOperation.SAVING) &&
            !mutableOperation.compareAndSet(TimerOperation.FAILED, TimerOperation.SAVING)
        ) return

        viewModelScope.launch {
            val saved = try {
                timer.command(kitId, command)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                false
            }
            mutableOperation.value = if (saved) TimerOperation.IDLE else TimerOperation.FAILED
        }
    }
}
