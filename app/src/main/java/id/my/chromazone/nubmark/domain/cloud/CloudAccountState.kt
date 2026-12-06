package id.my.chromazone.nubmark.domain.cloud

internal sealed interface CloudAccountState {
    data object Unavailable : CloudAccountState
    data object Guest : CloudAccountState
    data class SignedIn(val email: String, val uploadAllowed: Boolean) : CloudAccountState
}

internal enum class CloudAccountIssue {
    UNAVAILABLE,
    INVALID_INPUT,
    REJECTED,
    ALREADY_REGISTERED,
    RATE_LIMITED,
    CONNECTION,
    STORAGE,
}
