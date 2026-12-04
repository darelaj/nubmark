package id.my.chromazone.nubmark.feature.kitform

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.core.navigation.AddKitDestination
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.WishlistPurchaseResult
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import id.my.chromazone.nubmark.domain.usecase.PurchaseDetails
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal enum class KitField { NAME, SCALE, SERIES, PRICE, SHOP, NOTES }

internal sealed interface AddKitEvent {
    data class TextChanged(val field: KitField, val value: String) : AddKitEvent
    data class GradeSelected(val grade: KitGrade) : AddKitEvent
    data class DateSelected(val epochMillis: Long?) : AddKitEvent
    data object Save : AddKitEvent
    data object Delete : AddKitEvent
    data object Retry : AddKitEvent
}

internal enum class KitFormLoad { READY, LOADING, FAILED, MISSING }

internal data class AddKitState(
    val wishlist: Boolean,
    val editing: Boolean = false,
    val movingToCollection: Boolean = false,
    val load: KitFormLoad = KitFormLoad.READY,
    val status: KitStatus = if (wishlist) KitStatus.WISHLIST else KitStatus.BACKLOG,
    val name: String = "",
    val grade: KitGrade? = null,
    val scale: String = "",
    val series: String = "",
    val price: String = "",
    val shop: String = "",
    val notes: String = "",
    val purchaseDate: Long? = null,
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val deleteFailed: Boolean = false,
    val hasPurchase: Boolean = false,
) {
    val amount: Long? get() = price.trim().toLongOrNull()?.takeIf { it >= 0 }
    val nameError: Boolean get() = showErrors && name.isBlank()
    val gradeError: Boolean get() = showErrors && grade == null
    val scaleRequired: Boolean get() = !wishlist && !editing
    val scaleError: Boolean get() = showErrors && scaleRequired && scale.isBlank()
    val amountError: Boolean get() = showErrors && price.isNotBlank() && amount == null
}

internal enum class AddKitEffect { SAVED, DELETED, MOVED }

@HiltViewModel
internal class AddKitViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val collection: CollectionUseCases,
) : ViewModel() {
    private val destination = savedStateHandle.toRoute<AddKitDestination>()
    private val kitId = destination.kitId?.let(UUID::fromString)
    private val mutableState = MutableStateFlow(
        AddKitState(
            wishlist = destination.wishlist,
            editing = kitId != null && !destination.moveToCollection,
            movingToCollection = destination.moveToCollection,
            load = if (kitId != null) KitFormLoad.LOADING else KitFormLoad.READY,
        ),
    )
    val state = mutableState.asStateFlow()
    private val effect = Channel<AddKitEffect>(Channel.BUFFERED)
    val effects = effect.receiveAsFlow()

    init {
        if (kitId != null) loadKit(kitId)
    }

    fun onEvent(event: AddKitEvent) {
        val current = mutableState.value
        if (current.saving) return
        if (event == AddKitEvent.Retry && current.load == KitFormLoad.FAILED && kitId != null) {
            loadKit(kitId)
            return
        }
        if (current.load != KitFormLoad.READY) return
        mutableState.value = when (event) {
            is AddKitEvent.TextChanged -> when (event.field) {
                KitField.NAME -> current.copy(name = event.value)
                KitField.SCALE -> current.copy(scale = event.value)
                KitField.SERIES -> current.copy(series = event.value)
                KitField.PRICE -> current.copy(price = event.value)
                KitField.SHOP -> current.copy(shop = event.value)
                KitField.NOTES -> current.copy(notes = event.value)
            }
            is AddKitEvent.GradeSelected -> current.copy(grade = event.grade)
            is AddKitEvent.DateSelected -> current.copy(purchaseDate = event.epochMillis)
            AddKitEvent.Save -> {
                save(current)
                return
            }
            AddKitEvent.Delete -> {
                if (kitId != null && current.editing) delete(kitId, current)
                return
            }
            AddKitEvent.Retry -> return
        }.copy(saveFailed = false, deleteFailed = false)
    }

    private fun loadKit(id: UUID) {
        mutableState.value = mutableState.value.copy(load = KitFormLoad.LOADING)
        viewModelScope.launch {
            try {
                val current = mutableState.value
                if (current.movingToCollection) {
                    val kit = collection.findKit(id)
                    mutableState.value = if (kit?.status == KitStatus.WISHLIST) {
                        current.copy(name = kit.name, load = KitFormLoad.READY)
                    } else {
                        current.copy(load = KitFormLoad.MISSING)
                    }
                    return@launch
                }
                val record = collection.findKitForEdit(id)
                mutableState.value = if (record == null) {
                    current.copy(load = KitFormLoad.MISSING)
                } else {
                    val (kit, purchase) = record
                    val wishlist = kit.status == KitStatus.WISHLIST
                    current.copy(
                        wishlist = wishlist,
                        load = KitFormLoad.READY,
                        status = kit.status,
                        name = kit.name,
                        grade = kit.grade,
                        scale = kit.scale.orEmpty(),
                        series = kit.series.orEmpty(),
                        price = (if (wishlist) kit.targetPrice else purchase?.amount)?.toString().orEmpty(),
                        notes = kit.notes.orEmpty(),
                        purchaseDate = purchase?.date,
                        hasPurchase = purchase != null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(load = KitFormLoad.FAILED)
            }
        }
    }

    private fun save(current: AddKitState) {
        val checked = current.copy(showErrors = true, saveFailed = false, deleteFailed = false)
        val grade = checked.grade
        val invalidKit = !checked.movingToCollection && (checked.nameError || grade == null || checked.scaleError)
        if (checked.amountError || invalidKit) {
            mutableState.value = checked
            return
        }

        mutableState.value = checked.copy(saving = true)
        viewModelScope.launch {
            try {
                val amount = checked.amount
                val purchase = amount?.let {
                    PurchaseDetails(
                        amount = it,
                        shop = checked.shop,
                        purchasedAt = checked.purchaseDate?.let(Instant::ofEpochMilli),
                    )
                }
                if (checked.movingToCollection) {
                    val result = collection.purchaseWishlistKit(checkNotNull(kitId), purchase)
                    if (result == WishlistPurchaseResult.MOVED) {
                        effect.send(AddKitEffect.MOVED)
                    } else {
                        mutableState.value = checked.copy(load = KitFormLoad.MISSING)
                    }
                    return@launch
                }
                val input = KitInput(
                    name = checked.name,
                    grade = checkNotNull(grade),
                    status = checked.status,
                    series = checked.series,
                    scale = checked.scale,
                    notes = checked.notes,
                    targetPrice = amount.takeIf { checked.wishlist },
                    purchase = purchase.takeUnless { checked.wishlist },
                )
                if (kitId == null) {
                    collection.createKit(input)
                } else if (!collection.editKit(kitId, input)) {
                    mutableState.value = checked.copy(load = KitFormLoad.MISSING)
                    return@launch
                }
                effect.send(AddKitEffect.SAVED)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = checked.copy(saveFailed = true)
            }
        }
    }

    private fun delete(id: UUID, current: AddKitState) {
        mutableState.value = current.copy(saving = true, saveFailed = false, deleteFailed = false)
        viewModelScope.launch {
            try {
                if (collection.removeKit(id)) {
                    effect.send(AddKitEffect.DELETED)
                } else {
                    mutableState.value = current.copy(load = KitFormLoad.MISSING)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = current.copy(saveFailed = false, deleteFailed = true)
            }
        }
    }
}
