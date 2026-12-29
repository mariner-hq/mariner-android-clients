package blue.mariner.mariner.tv.login

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ServerAddress

internal enum class TvLoginStep(val initialFocus: TvLoginField) {
    Server(TvLoginField.Server),
    Credentials(TvLoginField.Username)
}

enum class TvLoginField { Server, Username, Password }

internal val TvLoginField.step: TvLoginStep
    get() = when (this) {
        TvLoginField.Server -> TvLoginStep.Server
        TvLoginField.Username, TvLoginField.Password -> TvLoginStep.Credentials
    }

internal enum class TvLoginBackAction { DismissIme, ToServer, Exit }

/**
 * Pure TV sign-in flow rules: a fresh install starts with server entry, a
 * remembered server opens credentials directly, and errors return focus to
 * the field that needs attention.
 */
internal object TvLoginFlow {
    fun initialStep(state: TvLoginUiState): TvLoginStep =
        if (isValidServerAddress(state.serverAddress)) {
            TvLoginStep.Credentials
        } else {
            TvLoginStep.Server
        }

    fun stepAfterAddressRestored(
        current: TvLoginStep,
        serverWasEdited: Boolean,
        serverAddress: String
    ): TvLoginStep = if (
        !serverWasEdited &&
        isValidServerAddress(serverAddress) &&
        current == TvLoginStep.Server
    ) {
        TvLoginStep.Credentials
    } else {
        current
    }

    fun canContinueFromServer(state: TvLoginUiState): Boolean =
        state.serverAddress.isNotBlank() && !state.isSubmitting

    fun isValidServerAddress(raw: String): Boolean = ServerAddress.normalize(raw) != null

    /** Safe normalized address for summaries, without queries or credentials. */
    fun displayServerAddress(state: TvLoginUiState): String? =
        ServerAddress.normalize(state.serverAddress)

    /** Normalized effective address shown beside the cleartext warning, never raw credentials. */
    fun effectiveHttpWarningAddress(raw: String): String? =
        ServerAddress.effectiveRemoteHttpAddress(raw)

    fun shouldClearPasswordOnServerChange(previous: String, next: String): Boolean =
        previous.trim() != next.trim()

    /** Typed classification from the ViewModel for sign-in failures. */
    fun failureTarget(error: MarinerError): TvLoginField? = when (error) {
        is MarinerError.InvalidServerAddress,
        is MarinerError.Network -> TvLoginField.Server
        is MarinerError.Unauthorized -> null
        is MarinerError.Server,
        is MarinerError.Decoding -> TvLoginField.Password
    }

    fun validationFailureTarget(
        serverAddress: String,
        username: String,
        password: String
    ): TvLoginField = when {
        serverAddress.isBlank() || !isValidServerAddress(serverAddress) -> TvLoginField.Server
        username.isBlank() -> TvLoginField.Username
        password.isEmpty() -> TvLoginField.Password
        else -> TvLoginField.Password
    }

    fun errorFocusTarget(state: TvLoginUiState): TvLoginField? {
        if (state.errorMessage == null) return null
        state.errorTarget?.let { return it }
        return validationFailureTarget(
            serverAddress = state.serverAddress.trim(),
            username = state.username,
            password = state.password
        )
    }

    fun backAction(step: TvLoginStep, isImeVisible: Boolean): TvLoginBackAction = when {
        isImeVisible -> TvLoginBackAction.DismissIme
        step == TvLoginStep.Credentials -> TvLoginBackAction.ToServer
        else -> TvLoginBackAction.Exit
    }
}
