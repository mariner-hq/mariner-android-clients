package blue.mariner.mariner.login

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

    override fun toString(): String =
        "LoginUiState(serverAddress=<redacted>, username=<redacted>, " +
            "password=<redacted>, isSubmitting=$isSubmitting, " +
            "errorMessage=$errorMessage, noticeMessage=$noticeMessage, " +
            "isCleartextRemote=$isCleartextRemote, failureTarget=$failureTarget)"
}
