package id.my.chromazone.nubmark.feature.cloud

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.data.remote.CloudAccounts
import id.my.chromazone.nubmark.data.sync.CloudConflict
import id.my.chromazone.nubmark.data.sync.CloudConflictChoice
import id.my.chromazone.nubmark.data.sync.CloudConflictResult
import id.my.chromazone.nubmark.data.sync.CloudWorkScheduler
import id.my.chromazone.nubmark.data.sync.RoomCloudConflicts
import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
import id.my.chromazone.nubmark.domain.cloud.CloudAccountState
import id.my.chromazone.nubmark.domain.cloud.CloudPhotoQueue
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class CloudSettingsState(
    val account: CloudAccountState,
    val busy: Boolean = false,
    val issue: CloudAccountIssue? = null,
    val conflicts: List<CloudConflict> = emptyList(),
    val conflictResult: CloudConflictResult? = null,
    val photoQueue: CloudPhotoQueue? = null,
)

internal sealed interface CloudSettingsEvent {
    data class SignIn(val email: String, val password: String) : CloudSettingsEvent {
        override fun toString(): String = "SignIn"
    }

    data class Register(val email: String, val password: String) : CloudSettingsEvent {
        override fun toString(): String = "Register"
    }

    data class SetConsent(val allowed: Boolean) : CloudSettingsEvent
    data class Resolve(val conflict: CloudConflict, val choice: CloudConflictChoice) : CloudSettingsEvent
    data object SignOut : CloudSettingsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class CloudSettingsViewModel @Inject constructor(
    private val accounts: CloudAccounts,
    private val scheduler: Optional<CloudWorkScheduler>,
    private val conflictRepository: RoomCloudConflicts,
) : ViewModel() {
    private val busy = MutableStateFlow(true)
    private val issue = MutableStateFlow<CloudAccountIssue?>(null)
    private val resolution = MutableStateFlow<CloudConflictResult?>(null)
    private val review = accounts.state.flatMapLatest { account ->
        val id = if (account is CloudAccountState.SignedIn && account.uploadAllowed) accounts.accountId() else null
        if (id == null) flowOf(Review()) else combine(
            conflictRepository.observe(id), conflictRepository.observePhotoQueue(id), ::Review,
        )
    }
    val state = combine(accounts.state, busy, issue, review, resolution) { account, isBusy, error, reviews, result ->
        CloudSettingsState(account, isBusy, error, reviews.conflicts, result, reviews.photoQueue)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        CloudSettingsState(accounts.state.value, busy = true),
    )

    init {
        viewModelScope.launch {
            try {
                issue.value = accounts.restore()
            } finally {
                busy.value = false
            }
        }
    }

    fun onEvent(event: CloudSettingsEvent) {
        if (!busy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                issue.value = null
                resolution.value = null
                issue.value = when (event) {
                    is CloudSettingsEvent.SignIn -> accounts.signIn(event.email, event.password)
                    is CloudSettingsEvent.Register -> accounts.register(event.email, event.password)
                    is CloudSettingsEvent.SetConsent -> setConsent(event.allowed)
                    is CloudSettingsEvent.Resolve -> resolve(event)
                    CloudSettingsEvent.SignOut -> signOut()
                }
            } catch (_: SQLiteException) {
                issue.value = CloudAccountIssue.STORAGE
            } catch (_: IllegalStateException) {
                issue.value = CloudAccountIssue.STORAGE
            } finally {
                busy.value = false
            }
        }
    }

    private suspend fun setConsent(allowed: Boolean): CloudAccountIssue? {
        val id = accounts.accountId() ?: return CloudAccountIssue.REJECTED
        val error = accounts.setUploadConsent(allowed)
        if (error == null) {
            if (allowed) scheduler.orElse(null)?.enable(id) else scheduler.orElse(null)?.disable(id)
        }
        return error
    }

    private suspend fun resolve(event: CloudSettingsEvent.Resolve): CloudAccountIssue? {
        val id = event.conflict.accountId
        if (accounts.uploadAccess(id) == null) return CloudAccountIssue.REJECTED
        val result = conflictRepository.resolve(id, event.conflict, event.choice)
        resolution.value = result
        if (result == CloudConflictResult.RESOLVED) scheduler.orElse(null)?.enable(id)
        return null
    }

    private data class Review(
        val conflicts: List<CloudConflict> = emptyList(),
        val photoQueue: CloudPhotoQueue? = null,
    )

    private suspend fun signOut(): CloudAccountIssue? {
        val id = accounts.accountId()
        val error = accounts.signOut()
        if (id != null && accounts.accountId() == null) scheduler.orElse(null)?.disable(id)
        return error
    }
}
