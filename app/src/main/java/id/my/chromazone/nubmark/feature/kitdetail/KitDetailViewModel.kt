package id.my.chromazone.nubmark.feature.kitdetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.core.navigation.KitDetailDestination
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal sealed interface KitDetailState {
    data object Loading : KitDetailState
    data object Missing : KitDetailState
    data object Failed : KitDetailState
    data class Ready(val kit: Kit) : KitDetailState
}

internal enum class KitDetailEvent { RETRY }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class KitDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    collection: CollectionUseCases,
) : ViewModel() {
    private val id = runCatching {
        UUID.fromString(savedStateHandle.toRoute<KitDetailDestination>().kitId)
    }.getOrNull()
    private val reload = MutableStateFlow(0)

    val state = reload.flatMapLatest {
        if (id == null) return@flatMapLatest flowOf(KitDetailState.Missing)
        collection.observeOwnedKit(id)
            .map<Kit?, KitDetailState> { kit ->
                if (kit == null) KitDetailState.Missing else KitDetailState.Ready(kit)
            }
            .onStart { emit(KitDetailState.Loading) }
            .catch { emit(KitDetailState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KitDetailState.Loading)

    fun onEvent(event: KitDetailEvent) {
        when (event) {
            KitDetailEvent.RETRY -> reload.update { it + 1 }
        }
    }
}
