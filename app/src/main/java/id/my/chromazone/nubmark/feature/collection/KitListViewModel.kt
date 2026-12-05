package id.my.chromazone.nubmark.feature.collection

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal enum class KitSort { RECENT, NAME, GRADE, TARGET_PRICE }

internal data class ListFilters(
    val query: String = "",
    val status: KitStatus? = null,
    val grade: KitGrade? = null,
    val sort: KitSort = KitSort.RECENT,
)

internal sealed interface KitListEvent {
    data class Search(val value: String) : KitListEvent
    data class Filter(val status: KitStatus?) : KitListEvent
    data class FilterGrade(val grade: KitGrade?) : KitListEvent
    data class Sort(val value: KitSort) : KitListEvent
    data object ClearFilters : KitListEvent
    data object Retry : KitListEvent
}

internal sealed interface KitListState {
    data object Loading : KitListState
    data object Failed : KitListState
    data class Ready(
        val owned: DisplayedKits,
        val wishlist: DisplayedKits,
        val filters: ListFilters,
        val progress: Map<UUID, BuildProgress> = emptyMap(),
    ) : KitListState
}

internal data class DisplayedKits(
    val total: Int,
    val matching: List<Kit>,
)

private fun List<Kit>.displayedKits(filters: ListFilters, wishlist: Boolean): DisplayedKits {
    val query = filters.query.trim()
    val filtered = filter { kit ->
        (wishlist || filters.status == null || kit.status == filters.status) &&
            (wishlist || filters.grade == null || kit.grade == filters.grade) &&
            (kit.name.contains(query, ignoreCase = true) ||
                kit.series?.contains(query, ignoreCase = true) == true)
    }
    val sortOrder = when (filters.sort) {
        KitSort.RECENT -> compareByDescending<Kit> { it.updatedAt }
        KitSort.NAME -> compareBy<Kit, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        KitSort.GRADE -> compareBy<Kit> { it.grade.ordinal }
        KitSort.TARGET_PRICE -> compareBy<Kit, Long?>(nullsLast()) { it.targetPrice }
    }
    return DisplayedKits(
        total = size,
        matching = filtered.sortedWith(sortOrder.thenBy { it.id }),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class KitListViewModel @Inject constructor(
    collection: CollectionUseCases,
    builds: BuildUseCases,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val initialStatus = savedStateHandle.get<String>("status")
    private val filters = MutableStateFlow(
        ListFilters(status = KitStatus.entries.firstOrNull { it.name == initialStatus }),
    )
    val state = reload.flatMapLatest {
        val filtered: Flow<KitListState> = combine(
            collection.observeCollection(), filters, builds.observeActiveProgress(),
        ) { kits, current, progress ->
            KitListState.Ready(
                owned = kits.owned.displayedKits(current, wishlist = false),
                wishlist = kits.wishlist.displayedKits(current, wishlist = true),
                filters = current,
                progress = progress,
            )
        }
        filtered.onStart { emit(KitListState.Loading) }.catch { emit(KitListState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KitListState.Loading)

    fun onEvent(event: KitListEvent) {
        when (event) {
            is KitListEvent.Search -> filters.update { it.copy(query = event.value) }
            is KitListEvent.Filter -> filters.update { it.copy(status = event.status) }
            is KitListEvent.FilterGrade -> filters.update { it.copy(grade = event.grade) }
            is KitListEvent.Sort -> filters.update { it.copy(sort = event.value) }
            KitListEvent.ClearFilters -> filters.update { it.copy(query = "", status = null, grade = null) }
            KitListEvent.Retry -> reload.update { it + 1 }
        }
    }
}
