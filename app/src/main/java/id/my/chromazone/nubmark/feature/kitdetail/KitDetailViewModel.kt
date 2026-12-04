package id.my.chromazone.nubmark.feature.kitdetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.core.navigation.KitDetailDestination
import id.my.chromazone.nubmark.domain.model.BuildLogEntry
import id.my.chromazone.nubmark.domain.model.BuildStage
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.buildProgress
import id.my.chromazone.nubmark.domain.usecase.BuildLogUseCases
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface KitDetailState {
    data object Loading : KitDetailState
    data object Missing : KitDetailState
    data object Failed : KitDetailState
    data class Ready(
        val kit: Kit,
        val stages: List<BuildStage> = emptyList(),
        val entries: List<BuildLogEntry> = emptyList(),
        val mutation: BuildMutation = BuildMutation.IDLE,
    ) : KitDetailState {
        val progress = stages.buildProgress()
    }
}

internal enum class BuildMutation { IDLE, SAVING, FAILED }

internal sealed interface KitDetailEvent {
    data object Retry : KitDetailEvent
    data class ChangeStatus(val transition: BuildTransition) : KitDetailEvent
    data class ChangeStageState(val stageId: UUID, val state: StageState) : KitDetailEvent
    data class RenameStage(val stageId: UUID, val name: String) : KitDetailEvent
    data class MoveStage(val stageId: UUID, val direction: StageDirection) : KitDetailEvent
    data class RemoveStage(val stageId: UUID) : KitDetailEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class KitDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    collection: CollectionUseCases,
    private val builds: BuildUseCases,
    private val journal: BuildLogUseCases,
) : ViewModel() {
    private val id = runCatching {
        UUID.fromString(savedStateHandle.toRoute<KitDetailDestination>().kitId)
    }.getOrNull()
    private val reload = MutableStateFlow(0)
    private val mutation = MutableStateFlow(BuildMutation.IDLE)
    private val editor = MutableStateFlow<JournalEditor?>(null)
    val journalEditor = editor.asStateFlow()

    private val content = reload.flatMapLatest {
        if (id == null) return@flatMapLatest flowOf(KitDetailState.Missing)
        combine<Kit?, List<BuildStage>, List<BuildLogEntry>, KitDetailState>(
            collection.observeOwnedKit(id),
            builds.observeStages(id),
            journal.observe(id),
        ) { kit, stages, entries ->
            if (kit == null) KitDetailState.Missing else KitDetailState.Ready(kit, stages, entries)
        }
            .onStart { emit(KitDetailState.Loading) }
            .catch { emit(KitDetailState.Failed) }
    }

    val state = combine(content, mutation) { detail, operation ->
        if (detail is KitDetailState.Ready) detail.copy(mutation = operation) else detail
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KitDetailState.Loading)

    fun onEvent(event: KitDetailEvent) {
        when (event) {
            KitDetailEvent.Retry -> reload.update { it + 1 }
            is KitDetailEvent.ChangeStatus -> mutate { builds.transition(it, event.transition) }
            is KitDetailEvent.ChangeStageState -> mutate { builds.setState(it, event.stageId, event.state) }
            is KitDetailEvent.RenameStage -> mutate { builds.rename(it, event.stageId, event.name) }
            is KitDetailEvent.MoveStage -> mutate { builds.move(it, event.stageId, event.direction) }
            is KitDetailEvent.RemoveStage -> mutate { builds.remove(it, event.stageId) }
        }
    }

    fun onJournalEvent(event: JournalEvent) {
        if (editor.value?.saving == true) return
        when (event) {
            JournalEvent.Add -> editor.value = JournalEditor(date = journal.today())
            is JournalEvent.Edit -> editor.value = JournalEditor(
                event.entry.id, event.entry.date, event.entry.title.orEmpty(), event.entry.body,
            )
            is JournalEvent.ChangeDate -> editor.update { it?.copy(date = event.date, failed = false) }
            is JournalEvent.ChangeTitle -> editor.update { it?.copy(title = event.title, failed = false) }
            is JournalEvent.ChangeBody -> editor.update { it?.copy(body = event.body, failed = false) }
            JournalEvent.Save -> changeJournal { kitId, draft ->
                journal.save(kitId, draft.entryId, draft.date, draft.title, draft.body)
            }
            JournalEvent.Remove -> changeJournal { kitId, draft ->
                draft.entryId?.let { journal.remove(kitId, it) } == true
            }
            JournalEvent.Close -> editor.value = null
        }
    }

    private fun changeJournal(action: suspend (UUID, JournalEditor) -> Boolean) {
        val kitId = id ?: return
        val draft = editor.value ?: return
        editor.value = draft.copy(saving = true, failed = false)
        viewModelScope.launch {
            editor.value = if (attemptWrite { action(kitId, draft) }) null else draft.copy(failed = true)
        }
    }

    private fun mutate(action: suspend (UUID) -> Boolean) {
        val kitId = id ?: return
        if (mutation.value == BuildMutation.SAVING) return
        mutation.value = BuildMutation.SAVING
        viewModelScope.launch {
            mutation.value = if (attemptWrite { action(kitId) }) BuildMutation.IDLE else BuildMutation.FAILED
        }
    }

    private suspend fun attemptWrite(action: suspend () -> Boolean): Boolean = try {
        action()
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        false
    }
}
