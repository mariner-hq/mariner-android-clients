package blue.mariner.mariner.login

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.session.restoreForSignIn
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns the login form, validation and typed error mapping. */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    serverAddressPreferences: ServerAddressPreferences,
    @ApplicationContext private val context: Context,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val state = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = state.asStateFlow()
    private val addressRestore = serverAddressPreferences.restoreForSignIn(
        scope = viewModelScope,
        onAddress = { address ->
            state.update { it.withServerAddress(address) }
        },
        onFailure = {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.errors_requestFailed),
                    failureTarget = LoginField.Server
                )
            }
        }
    )

    fun onServerAddressChange(value: String) {
        addressRestore.cancel()
        state.update { it.withServerAddress(value).clearFeedback() }
    }

    fun onUsernameChange(value: String) {
        state.update { it.copy(username = value).clearFeedback() }
    }

    fun onPasswordChange(value: String) {
        state.update { it.copy(password = value).clearFeedback() }
    }

    fun onReturnToServer() {
        state.update { current ->
            if (!LoginFlow.shouldClearCredentialErrorOnReturnToServer(current)) {
                current
            } else {
                current.copy(
                    errorMessage = null,
                    failureTarget = null
                )
            }
        }
    }

    /** Validates the server address with production rules before advancing. */
    fun onContinueFromServer(): Boolean {
        if (!validateServer(state.value)) return false
        state.update { it.clearFeedback() }
        return true
    }

    private fun validateServer(current: LoginUiState): Boolean {
        if (current.isSubmitting) return false
        if (LoginFlow.canContinueFromServer(current)) return true
        showError(R.string.login_invalidServer, LoginField.Server)
        return false
    }

    private fun showError(message: Int, target: LoginField) {
        state.update {
            it.copy(
                isSubmitting = false,
                errorMessage = context.getString(message),
                noticeMessage = null,
                failureTarget = target
            )
        }
    }

    fun submit() {
        val current = state.value
        if (!validateServer(current)) return
        val serverAddress = current.serverAddress.trim()
        val username = current.username.trim()
        val password = current.password
        if (username.isEmpty() || password.isEmpty()) {
            val target = if (username.isEmpty()) LoginField.Username else LoginField.Password
            showError(R.string.login_missingFields, target)
            return
        }
        state.update { it.clearFeedback().copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
                sessionGateway.signIn(serverAddress, username, password)
                state.update {
                    it.clearFeedback().copy(isSubmitting = false, username = "", password = "")
                }
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) {
                    state.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = null,
                            noticeMessage = context.getString(R.string.login_sessionExpired),
                            failureTarget = null
                        )
                    }
                } else {
                    state.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = errorMessages.loginMessage(error),
                            noticeMessage = null,
                            failureTarget = failureTargetFor(error)
                        )
                    }
                }
            } catch (_: SessionStorageException) {
                state.update {
                    it.copy(
                        isSubmitting = false,
                        password = "",
                        errorMessage = null,
                        noticeMessage = context.getString(R.string.login_sessionNotSaved),
                        failureTarget = null
                    )
                }
            } catch (_: IllegalArgumentException) {
                showError(R.string.login_missingFields, LoginField.Password)
            }
        }
    }

    private fun failureTargetFor(error: MarinerError): LoginField? = when (error) {
        is MarinerError.InvalidServerAddress,
        is MarinerError.Network -> LoginField.Server
        is MarinerError.Server,
        is MarinerError.Decoding -> LoginField.Password
        is MarinerError.Unauthorized -> null
    }
}
