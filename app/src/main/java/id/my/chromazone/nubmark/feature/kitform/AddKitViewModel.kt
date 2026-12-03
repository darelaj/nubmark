package id.my.chromazone.nubmark.feature.kitform

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.core.navigation.AddKitDestination
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.NewKit
import id.my.chromazone.nubmark.domain.usecase.PurchaseDetails
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal enum class KitField { NAME, SCALE, SERIES, PRICE, NOTES }

internal sealed interface AddKitEvent {
    data class TextChanged(val field: KitField, val value: String) : AddKitEvent
    data class GradeSelected(val grade: KitGrade) : AddKitEvent
    data class DateSelected(val epochMillis: Long?) : AddKitEvent
    data object Save : AddKitEvent
}

internal data class AddKitState(
    val wishlist: Boolean,
    val name: String = "",
    val grade: KitGrade? = null,
    val scale: String = "",
    val series: String = "",
    val price: String = "",
    val notes: String = "",
    val purchaseDate: Long? = null,
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val amount: Long? get() = price.trim().toLongOrNull()?.takeIf { it >= 0 }
    val nameError: Boolean get() = showErrors && name.isBlank()
    val gradeError: Boolean get() = showErrors && grade == null
    val scaleError: Boolean get() = showErrors && !wishlist && scale.isBlank()
    val amountError: Boolean get() = showErrors && price.isNotBlank() && amount == null
}

internal enum class AddKitEffect { SAVED }

@HiltViewModel
internal class AddKitViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val collection: CollectionUseCases,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        AddKitState(wishlist = savedStateHandle.toRoute<AddKitDestination>().wishlist),
    )
    val state = mutableState.asStateFlow()
    private val effect = Channel<AddKitEffect>(Channel.BUFFERED)
    val effects = effect.receiveAsFlow()

    fun onEvent(event: AddKitEvent) {
        val current = mutableState.value
        if (current.saving) return
        mutableState.value = when (event) {
            is AddKitEvent.TextChanged -> when (event.field) {
                KitField.NAME -> current.copy(name = event.value)
                KitField.SCALE -> current.copy(scale = event.value)
                KitField.SERIES -> current.copy(series = event.value)
                KitField.PRICE -> current.copy(price = event.value)
                KitField.NOTES -> current.copy(notes = event.value)
            }
            is AddKitEvent.GradeSelected -> current.copy(grade = event.grade)
            is AddKitEvent.DateSelected -> current.copy(purchaseDate = event.epochMillis)
            AddKitEvent.Save -> {
                save(current)
                return
            }
        }.copy(saveFailed = false)
    }

    private fun save(current: AddKitState) {
        val checked = current.copy(showErrors = true, saveFailed = false)
        val grade = checked.grade
        if (checked.nameError || grade == null || checked.scaleError || checked.amountError) {
            mutableState.value = checked
            return
        }

        mutableState.value = checked.copy(saving = true)
        viewModelScope.launch {
            try {
                val amount = checked.amount
                collection.createKit(
                    NewKit(
                        name = checked.name,
                        grade = grade,
                        status = if (checked.wishlist) KitStatus.WISHLIST else KitStatus.BACKLOG,
                        series = checked.series,
                        scale = checked.scale,
                        notes = checked.notes,
                        targetPrice = amount.takeIf { checked.wishlist },
                        purchase = if (!checked.wishlist && amount != null) {
                            PurchaseDetails(amount, purchasedAt = checked.purchaseDate?.let(Instant::ofEpochMilli))
                        } else {
                            null
                        },
                    ),
                )
                effect.send(AddKitEffect.SAVED)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = checked.copy(saveFailed = true)
            }
        }
    }
}
