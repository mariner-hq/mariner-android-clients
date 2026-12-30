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
    val isCleartextRemote: Boolean = false
) {
    val canSubmit: Boolean
        get() = canSubmitWithPassword(password.isNotEmpty())

    internal fun canSubmitWithPassword(hasPassword: Boolean): Boolean =
        serverAddress.isNotBlank() && username.isNotBlank() && hasPassword && !isSubmitting

    override fun toString(): String =
        "TvLoginUiState(serverAddress=<redacted>, username=<redacted>, " +
            "password=<redacted>, isSubmitting=$isSubmitting, " +
            "errorMessage=$errorMessage, errorTarget=$errorTarget, " +
            "noticeMessage=$noticeMessage, isCleartextRemote=$isCleartextRemote)"
}
