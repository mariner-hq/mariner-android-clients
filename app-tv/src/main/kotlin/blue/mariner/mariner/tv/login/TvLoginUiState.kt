package blue.mariner.mariner.tv.login

/** Immutable TV sign-in state. Passwords stay only in this in-memory state. */
data class TvLoginUiState(
    val serverAddress: String = "",
    val username: String = "",
    val password: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val errorTarget: TvLoginField? = null,
    val noticeMessage: String? = null,
    val isCleartextRemote: Boolean = false,
    val deviceSignIn: TvDeviceSignInState? = null
) {
    val canSubmit: Boolean
        get() = canSubmitWithPassword(password.isNotEmpty())

    internal fun canSubmitWithPassword(hasPassword: Boolean): Boolean =
        serverAddress.isNotBlank() &&
            username.isNotBlank() &&
            hasPassword &&
            !isSubmitting &&
            deviceSignIn == null

    override fun toString(): String =
        "TvLoginUiState(serverAddress=<redacted>, username=<redacted>, " +
            "password=<redacted>, isSubmitting=$isSubmitting, " +
            "errorMessage=$errorMessage, errorTarget=$errorTarget, " +
            "noticeMessage=$noticeMessage, isCleartextRemote=$isCleartextRemote)"
}

sealed interface TvDeviceSignInState {
    data object Starting : TvDeviceSignInState

    data class Waiting(
        val userCode: String,
        val verificationUrl: String,
        val retrying: Boolean = false
    ) : TvDeviceSignInState {
        override fun toString() = "Waiting(<redacted>, retrying=$retrying)"
    }

    data class Failed(val message: String) : TvDeviceSignInState
}
