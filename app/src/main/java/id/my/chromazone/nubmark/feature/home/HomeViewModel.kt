package id.my.chromazone.nubmark.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.Greeting
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.HomeSummary
import id.my.chromazone.nubmark.domain.usecase.StatisticsTotals
import id.my.chromazone.nubmark.domain.usecase.StatisticsUseCases
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal sealed interface HomeState {
    data object Loading : HomeState
    data object Failed : HomeState
    data class Ready(
        val summary: HomeSummary,
        val progress: Map<UUID, BuildProgress> = emptyMap(),
        val statistics: StatisticsTotals? = null,
        val greeting: Greeting = Greeting.MORNING,
    ) : HomeState
}

internal enum class HomeEvent { RETRY }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class HomeViewModel @Inject constructor(
    collection: CollectionUseCases,
    builds: BuildUseCases,
    statistics: StatisticsUseCases,
    clock: Clock,
) : ViewModel() {
    private val reload = MutableStateFlow(0)

    // Rechecked every minute so the greeting changes while Home stays open.
    private val greeting = flow {
        while (true) {
            emit(Greeting.at(clock.instant().atZone(ZoneId.systemDefault()).hour))
            delay(60_000)
        }
    }.distinctUntilChanged()

    val state = reload.flatMapLatest {
        val dashboard: Flow<HomeState> = combine(
            collection.observeHomeSummary(),
            builds.observeActiveProgress(),
            statistics.observeTotals().map<StatisticsTotals, StatisticsTotals?> { it }
                .onStart { emit(null) }.catch { emit(null) },
            greeting,
        ) { summary, progress, totals, currentGreeting ->
            HomeState.Ready(summary, progress, totals, currentGreeting)
        }
        dashboard
            .onStart { emit(HomeState.Loading) }
            .catch { emit(HomeState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState.Loading)

    fun onEvent(event: HomeEvent) {
        when (event) {
            HomeEvent.RETRY -> reload.update { it + 1 }
        }
    }
}
