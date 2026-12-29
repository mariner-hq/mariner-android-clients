package blue.mariner.mariner.login

import blue.mariner.mariner.core.api.ServerAddress

/** Immutable sign-in form state. Passwords stay only in this in-memory state. */
data class LoginUiState(
    val serverAddress: String = "",
    val username: String = "",
    val password: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val noticeMessage: String? = null,
    val isCleartextRemote: Boolean = false,
    val failureTarget: LoginField? = null
) {
    val canSubmit: Boolean
        get() = serverAddress.isNotBlank() &&
            username.isNotBlank() &&
            password.isNotEmpty() &&
            !isSubmitting

    internal fun withServerAddress(value: String): LoginUiState {
        val changed = LoginFlow.shouldClearPasswordOnServerChange(serverAddress, value)
        return copy(
            serverAddress = value,
            password = if (changed) "" else password,
            isCleartextRemote = ServerAddress.isCleartextRemote(value)
        )
    }

    internal fun clearFeedback() =
        copy(errorMessage = null, noticeMessage = null, failureTarget = null)

    override fun toString(): String =
        "LoginUiState(serverAddress=<redacted>, username=<redacted>, " +
            "password=<redacted>, isSubmitting=$isSubmitting, " +
            "errorMessage=$errorMessage, noticeMessage=$noticeMessage, " +
            "isCleartextRemote=$isCleartextRemote, failureTarget=$failureTarget)"
}
