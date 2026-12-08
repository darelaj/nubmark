package id.my.chromazone.nubmark.feature.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.domain.usecase.CollectionStatistics
import id.my.chromazone.nubmark.domain.usecase.StatisticsUseCases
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

internal sealed interface StatisticsState {
    data object Loading : StatisticsState
    data object Failed : StatisticsState
    data class Ready(val statistics: CollectionStatistics) : StatisticsState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class StatisticsViewModel @Inject constructor(statistics: StatisticsUseCases) : ViewModel() {
    private val reload = MutableStateFlow(0)

    val state = reload.flatMapLatest {
        statistics.observeCollection()
            .map<CollectionStatistics, StatisticsState> { StatisticsState.Ready(it) }
            .onStart { emit(StatisticsState.Loading) }
            .catch { emit(StatisticsState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatisticsState.Loading)

    fun retry() = reload.update { it + 1 }
}
