package id.my.chromazone.nubmark.feature.cloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.my.chromazone.nubmark.data.remote.CloudAccounts
import id.my.chromazone.nubmark.domain.cloud.CloudAccountIssue
import id.my.chromazone.nubmark.domain.cloud.CloudAccountState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class CloudSettingsState(
    val account: CloudAccountState,
    val busy: Boolean = false,
    val issue: CloudAccountIssue? = null,
)

internal sealed interface CloudSettingsEvent {
    data class SignIn(val email: String, val password: String) : CloudSettingsEvent {
        override fun toString(): String = "SignIn"
    }

    data class Register(val email: String, val password: String) : CloudSettingsEvent {
        override fun toString(): String = "Register"
    }

    data class SetConsent(val allowed: Boolean) : CloudSettingsEvent
    data object SignOut : CloudSettingsEvent
}

@HiltViewModel
internal class CloudSettingsViewModel @Inject constructor(
    private val accounts: CloudAccounts,
) : ViewModel() {
    private val busy = MutableStateFlow(true)
    private val issue = MutableStateFlow<CloudAccountIssue?>(null)
    val state = combine(accounts.state, busy, issue, ::CloudSettingsState).stateIn(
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
                issue.value = when (event) {
                    is CloudSettingsEvent.SignIn -> accounts.signIn(event.email, event.password)
                    is CloudSettingsEvent.Register -> accounts.register(event.email, event.password)
                    is CloudSettingsEvent.SetConsent -> accounts.setUploadConsent(event.allowed)
                    CloudSettingsEvent.SignOut -> accounts.signOut()
                }
            } finally {
                busy.value = false
            }
        }
    }
}
