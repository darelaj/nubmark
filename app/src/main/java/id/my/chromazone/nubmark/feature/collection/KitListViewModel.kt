package id.my.chromazone.nubmark.feature.collection

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitCollection
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal enum class KitSort { RECENT, NAME, GRADE, TARGET_PRICE }

internal data class ListFilters(
    val query: String = "",
    val status: KitStatus? = null,
    val sort: KitSort = KitSort.RECENT,
)

internal sealed interface KitListEvent {
    data class Search(val value: String) : KitListEvent
    data class Filter(val status: KitStatus?) : KitListEvent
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
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val initialStatus = savedStateHandle.get<String>("status")
    private val filters = MutableStateFlow(
        ListFilters(status = KitStatus.entries.firstOrNull { it.name == initialStatus }),
    )
    private val data = reload.flatMapLatest {
        collection.observeCollection()
            .map<KitCollection, Result<KitCollection>?> { Result.success(it) }
            .onStart { emit(null) }
            .catch { emit(Result.failure(it)) }
    }
    val state = combine(data, filters) { value, current ->
        value?.fold(
            onSuccess = {
                KitListState.Ready(
                    owned = it.owned.displayedKits(current, wishlist = false),
                    wishlist = it.wishlist.displayedKits(current, wishlist = true),
                    filters = current,
                )
            },
            onFailure = { KitListState.Failed },
        ) ?: KitListState.Loading
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KitListState.Loading)

    fun onEvent(event: KitListEvent) {
        when (event) {
            is KitListEvent.Search -> filters.update { it.copy(query = event.value) }
            is KitListEvent.Filter -> filters.update { it.copy(status = event.status) }
            is KitListEvent.Sort -> filters.update { it.copy(sort = event.value) }
            KitListEvent.ClearFilters -> filters.update { it.copy(query = "", status = null) }
            KitListEvent.Retry -> reload.update { it + 1 }
        }
    }
}
