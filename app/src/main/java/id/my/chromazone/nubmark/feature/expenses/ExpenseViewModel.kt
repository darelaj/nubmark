package id.my.chromazone.nubmark.feature.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.core.navigation.ExpenseDestination
import id.my.chromazone.nubmark.domain.model.Expense
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.repository.ExpenseInput
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.ExpenseLedger
import id.my.chromazone.nubmark.domain.usecase.ExpenseUseCases
import id.my.chromazone.nubmark.domain.usecase.MAX_EXPENSE_NOTE_LENGTH
import id.my.chromazone.nubmark.domain.usecase.MAX_EXPENSE_SHOP_LENGTH
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface ExpenseState {
    data object Loading : ExpenseState
    data object Failed : ExpenseState
    data object Missing : ExpenseState
    data class Ready(val kitName: String?, val ledger: ExpenseLedger) : ExpenseState
}

internal data class ExpenseEditor(
    val existing: UUID? = null,
    val category: ExpenseCategory = ExpenseCategory.PAINT,
    val amount: String = "",
    val date: Long,
    val shop: String = "",
    val note: String = "",
    val saving: Boolean = false,
    val failed: Boolean = false,
)

internal sealed interface ExpenseEvent {
    data object Retry : ExpenseEvent
    data object Add : ExpenseEvent
    data object CloseEditor : ExpenseEvent
    data object Save : ExpenseEvent
    data class Edit(val entry: Expense) : ExpenseEvent
    data class Remove(val entry: Expense) : ExpenseEvent
    data class Category(val value: ExpenseCategory) : ExpenseEvent
    data class Amount(val value: String) : ExpenseEvent
    data class Date(val value: Long) : ExpenseEvent
    data class Shop(val value: String) : ExpenseEvent
    data class Note(val value: String) : ExpenseEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class ExpenseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    collection: CollectionUseCases,
    private val expenses: ExpenseUseCases,
) : ViewModel() {
    private val destination = savedStateHandle.toRoute<ExpenseDestination>()
    private val kitId = destination.kitId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    private val reload = MutableStateFlow(0)
    private val mutableEditor = MutableStateFlow<ExpenseEditor?>(null)
    val editor = mutableEditor.asStateFlow()
    private val mutableRemoveFailed = MutableStateFlow(false)
    val removeFailed = mutableRemoveFailed.asStateFlow()

    private val kit = kitId?.let(collection::observeOwnedKit) ?: flowOf(null)
    val state = reload.flatMapLatest {
        val content: Flow<ExpenseState> = combine(kit, expenses.observe(kitId)) { owner, ledger ->
            if (destination.kitId != null && owner == null) ExpenseState.Missing
            else ExpenseState.Ready(owner?.name, ledger)
        }
        content.onStart { emit(ExpenseState.Loading) }.catch { emit(ExpenseState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpenseState.Loading)

    fun onEvent(event: ExpenseEvent) {
        if (editor.value?.saving == true && event != ExpenseEvent.Retry) return
        when (event) {
            ExpenseEvent.Retry -> reload.update { it + 1 }
            ExpenseEvent.Add -> mutableEditor.value = ExpenseEditor(date = expenses.today())
            ExpenseEvent.CloseEditor -> mutableEditor.value = null
            ExpenseEvent.Save -> save()
            is ExpenseEvent.Edit -> if (event.entry.category != ExpenseCategory.KIT) {
                val entry = event.entry
                mutableEditor.value = ExpenseEditor(
                    entry.id, entry.category, entry.amount.toString(), entry.date, entry.shop.orEmpty(), entry.note.orEmpty(),
                )
            }
            is ExpenseEvent.Remove -> viewModelScope.launch {
                mutableRemoveFailed.value = !attempt { expenses.remove(kitId, event.entry.id) }
            }
            is ExpenseEvent.Category -> update { it.copy(category = event.value) }
            is ExpenseEvent.Amount -> update { it.copy(amount = event.value.take(40)) }
            is ExpenseEvent.Date -> update { it.copy(date = event.value) }
            is ExpenseEvent.Shop -> update { it.copy(shop = event.value.take(MAX_EXPENSE_SHOP_LENGTH)) }
            is ExpenseEvent.Note -> update { it.copy(note = event.value.take(MAX_EXPENSE_NOTE_LENGTH)) }
        }
    }

    private fun update(transform: (ExpenseEditor) -> ExpenseEditor) =
        mutableEditor.update { it?.let(transform)?.copy(failed = false) }

    private fun save() {
        val draft = editor.value ?: return
        val amount = draft.amount.toLongOrNull()?.takeIf { it > 0 } ?: return
        mutableEditor.value = draft.copy(saving = true, failed = false)
        viewModelScope.launch {
            val saved = attempt {
                expenses.save(kitId, draft.existing, ExpenseInput(draft.category, amount, draft.date, draft.shop, draft.note))
            }
            mutableEditor.value = if (saved) null else draft.copy(failed = true)
        }
    }

    private suspend fun attempt(action: suspend () -> Boolean): Boolean = try {
        action()
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        false
    }
}
