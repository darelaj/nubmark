package id.my.chromazone.nubmark.feature.kitdetail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.my.chromazone.nubmark.core.navigation.KitDetailDestination
import id.my.chromazone.nubmark.domain.model.BuildLogEntry
import id.my.chromazone.nubmark.domain.model.BuildSession
import id.my.chromazone.nubmark.domain.model.BuildStage
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitPhoto
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.buildProgress
import id.my.chromazone.nubmark.domain.repository.BuildCardRenderer
import id.my.chromazone.nubmark.domain.repository.PhotoSource
import id.my.chromazone.nubmark.domain.usecase.BuildLogUseCases
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.ExpenseUseCases
import id.my.chromazone.nubmark.domain.usecase.KitPhotoUseCases
import id.my.chromazone.nubmark.timer.BuildTimer
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
        val photos: List<KitPhoto> = emptyList(),
        val sessions: List<BuildSession> = emptyList(),
        val mutation: DetailMutation = DetailMutation.IDLE,
        val photoMutation: DetailMutation = DetailMutation.IDLE,
        val purchasedAt: Long? = null,
    ) : KitDetailState {
        val progress = stages.buildProgress()
    }
}

internal enum class DetailMutation { IDLE, SAVING, FAILED }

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
    expenses: ExpenseUseCases,
    private val builds: BuildUseCases,
    private val journal: BuildLogUseCases,
    private val photos: KitPhotoUseCases,
    private val timer: BuildTimer,
    private val cardRenderer: BuildCardRenderer,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val id = runCatching {
        UUID.fromString(savedStateHandle.toRoute<KitDetailDestination>().kitId)
    }.getOrNull()
    private val reload = MutableStateFlow(0)
    private val mutation = MutableStateFlow(DetailMutation.IDLE)
    private val photoMutation = MutableStateFlow(DetailMutation.IDLE)
    private val editor = MutableStateFlow<JournalEditor?>(null)
    val journalEditor = editor.asStateFlow()
    private val card = MutableStateFlow<BuildCard?>(null)
    val buildCard = card.asStateFlow()
    private var cardJob: Job? = null

    private val content = reload.flatMapLatest {
        if (id == null) return@flatMapLatest flowOf(KitDetailState.Missing)
        val detail: Flow<KitDetailState> = combine(
            collection.observeOwnedKit(id),
            builds.observeStages(id),
            journal.observe(id),
            photos.observe(id),
            timer.observeSessions(id),
        ) { kit, stages, entries, gallery, sessions ->
            if (kit == null) KitDetailState.Missing else KitDetailState.Ready(kit, stages, entries, gallery, sessions)
        }
        val purchaseDate = expenses.observe(id)
            .map { ledger -> ledger.entries.firstOrNull { it.category == ExpenseCategory.KIT }?.date }
            .onStart { emit(null) }
            .catch { emit(null) }
        detail
            .combine(purchaseDate) { current, date ->
                if (current is KitDetailState.Ready) current.copy(purchasedAt = date) else current
            }
            .onStart { emit(KitDetailState.Loading) }
            .catch { emit(KitDetailState.Failed) }
    }

    val state = combine(content, mutation, photoMutation) { detail, operation, mediaOperation ->
        if (detail is KitDetailState.Ready) {
            detail.copy(mutation = operation, photoMutation = mediaOperation)
        } else {
            detail
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KitDetailState.Loading)

    fun onEvent(event: KitDetailEvent) {
        when (event) {
            KitDetailEvent.Retry -> reload.update { it + 1 }
            is KitDetailEvent.ChangeStatus -> mutate { timer.transition(it, event.transition) }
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

    fun onPhotoEvent(event: KitPhotoEvent) {
        val kitId = id ?: return
        if (photoMutation.value == DetailMutation.SAVING) return
        photoMutation.value = DetailMutation.SAVING
        viewModelScope.launch {
            val success = attemptWrite {
                when (event) {
                    is KitPhotoEvent.Import -> photos.importPhoto(kitId, event.type, event.entryId, PhotoSource {
                        context.contentResolver.openInputStream(event.uri) ?: throw IOException("Could not open photo.")
                    })
                    is KitPhotoEvent.UseAsCover -> photos.setCover(kitId, event.photoId)
                    is KitPhotoEvent.Remove -> photos.remove(kitId, event.photoId)
                }
            }
            photoMutation.value = if (success) DetailMutation.IDLE else DetailMutation.FAILED
        }
    }

    fun onBuildCardEvent(event: BuildCardEvent) {
        cardJob?.cancel()
        when (event) {
            BuildCardEvent.Close -> card.value = null
            is BuildCardEvent.Create -> {
                card.value = BuildCard(event.content)
                cardJob = viewModelScope.launch {
                    card.value = try {
                        BuildCard(event.content, file = cardRenderer.render(event.content))
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        BuildCard(event.content, failed = true)
                    }
                }
            }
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
        if (mutation.value == DetailMutation.SAVING) return
        mutation.value = DetailMutation.SAVING
        viewModelScope.launch {
            mutation.value = if (attemptWrite { action(kitId) }) DetailMutation.IDLE else DetailMutation.FAILED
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
