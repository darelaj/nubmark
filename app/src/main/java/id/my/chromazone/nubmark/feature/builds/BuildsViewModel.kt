package id.my.chromazone.nubmark.feature.builds

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.domain.model.ActiveBuild
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal sealed interface BuildsState {
    data object Loading : BuildsState
    data object Failed : BuildsState
    data class Ready(val builds: List<ActiveBuild>) : BuildsState
}

internal enum class BuildsEvent { RETRY }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class BuildsViewModel @Inject constructor(builds: BuildUseCases) : ViewModel() {
    private val reload = MutableStateFlow(0)

    val state = reload.flatMapLatest {
        builds.observeActiveBuilds()
            .map<List<ActiveBuild>, BuildsState> { BuildsState.Ready(it) }
            .onStart { emit(BuildsState.Loading) }
            .catch { emit(BuildsState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BuildsState.Loading)

    fun onEvent(event: BuildsEvent) {
        when (event) {
            BuildsEvent.RETRY -> reload.update { it + 1 }
        }
    }
}
