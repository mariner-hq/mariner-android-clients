package blue.mariner.mariner.login

import blue.mariner.mariner.core.api.ServerAddress

internal enum class LoginStep { Server, Credentials }

enum class LoginField { Server, Username, Password }

/**
 * Pure sign-in flow rules: a fresh install starts with server entry, a
 * remembered valid server opens credentials directly, and typed failures return
 * focus to the field that needs attention.
 */
internal object LoginFlow {
    fun initialStep(state: LoginUiState): LoginStep =
        resolvedStep(state, serverEntryRequested = false)

    fun resolvedStep(state: LoginUiState, serverEntryRequested: Boolean): LoginStep {
        if (serverEntryRequested) return LoginStep.Server
        val validAddress = ServerAddress.normalize(state.serverAddress) != null
        return when {
            !validAddress -> LoginStep.Server
            state.failureTarget == LoginField.Server -> LoginStep.Server
            else -> LoginStep.Credentials
        }
    }

    fun canAttemptServerContinue(state: LoginUiState): Boolean =
        state.serverAddress.isNotBlank() && !state.isSubmitting

    fun canContinueFromServer(state: LoginUiState): Boolean =
        ServerAddress.normalize(state.serverAddress) != null && !state.isSubmitting

    fun shouldClearPasswordOnServerChange(previous: String, next: String): Boolean =
        serverIdentity(previous) != serverIdentity(next)

    fun errorFocusTarget(state: LoginUiState): LoginField? =
        if (state.errorMessage == null) null else state.failureTarget

    /**
     * Credential validation and sign-in failures belong to the credentials
     * step. Leaving that step clears them, while server-targeted guidance stays.
     */
    fun shouldClearCredentialErrorOnReturnToServer(state: LoginUiState): Boolean =
        state.errorMessage != null &&
            (
                state.failureTarget == LoginField.Username ||
                    state.failureTarget == LoginField.Password
                )

    /** Normalized remote plain-HTTP address shown by the cleartext warning. */
    fun cleartextWarningAddress(state: LoginUiState): String? =
        ServerAddress.effectiveRemoteHttpAddress(state.serverAddress)

    /** Safe normalized address for summaries, without queries or credentials. */
    fun displayServerAddress(state: LoginUiState): String? =
        ServerAddress.normalize(state.serverAddress)

    private fun serverIdentity(raw: String): String = ServerAddress.normalize(raw) ?: raw.trim()
}
