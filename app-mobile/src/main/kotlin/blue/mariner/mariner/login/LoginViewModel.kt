package blue.mariner.mariner.login

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns the login form, validation and typed error mapping. */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val serverAddressPreferences: ServerAddressPreferences,
    @ApplicationContext private val context: Context,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val state = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = state.asStateFlow()

    private var serverAddressEdited = false

    init {
        viewModelScope.launch {
            loadRememberedAddress()
        }
    }

    fun onServerAddressChange(value: String) {
        serverAddressEdited = true
        state.update { current ->
            val serverChanged = LoginFlow.shouldClearPasswordOnServerChange(
                previous = current.serverAddress,
                next = value
            )
            current.copy(
                serverAddress = value,
                password = if (serverChanged) "" else current.password,
                errorMessage = null,
                noticeMessage = null,
                failureTarget = null,
                isCleartextRemote = ServerAddress.isCleartextRemote(value)
            )
        }
    }

    fun onUsernameChange(value: String) {
        state.update {
            it.copy(
                username = value,
                errorMessage = null,
                noticeMessage = null,
                failureTarget = null
            )
        }
    }

    fun onPasswordChange(value: String) {
        state.update {
            it.copy(
                password = value,
                errorMessage = null,
                noticeMessage = null,
                failureTarget = null
            )
        }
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
        val current = state.value
        if (current.isSubmitting) return false
        if (ServerAddress.normalize(current.serverAddress) == null) {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.login_invalidServer),
                    noticeMessage = null,
                    failureTarget = LoginField.Server
                )
            }
            return false
        }
        state.update {
            it.copy(
                errorMessage = null,
                noticeMessage = null,
                failureTarget = null
            )
        }
        return true
    }

    fun submit() {
        val current = state.value
        if (current.isSubmitting) return
        val serverAddress = current.serverAddress.trim()
        val username = current.username.trim()
        val password = current.password
        if (ServerAddress.normalize(serverAddress) == null) {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.login_invalidServer),
                    noticeMessage = null,
                    failureTarget = LoginField.Server
                )
            }
            return
        }
        if (username.isEmpty() || password.isEmpty()) {
            val target = if (username.isEmpty()) {
                LoginField.Username
            } else {
                LoginField.Password
            }
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.login_missingFields),
                    noticeMessage = null,
                    failureTarget = target
                )
            }
            return
        }
        state.update {
            it.copy(
                isSubmitting = true,
                errorMessage = null,
                noticeMessage = null,
                failureTarget = null
            )
        }
        viewModelScope.launch {
            try {
                sessionGateway.signIn(serverAddress, username, password)
                state.update {
                    it.copy(
                        isSubmitting = false,
                        username = "",
                        password = "",
                        errorMessage = null,
                        noticeMessage = null,
                        failureTarget = null
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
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
                val target = if (username.isEmpty()) {
                    LoginField.Username
                } else {
                    LoginField.Password
                }
                state.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = context.getString(R.string.login_missingFields),
                        noticeMessage = null,
                        failureTarget = target
                    )
                }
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

    private suspend fun loadRememberedAddress() {
        try {
            val remembered = serverAddressPreferences.restore() ?: return
            state.update { current ->
                if (serverAddressEdited || current.serverAddress.isNotEmpty()) {
                    current
                } else {
                    current.copy(
                        serverAddress = remembered,
                        isCleartextRemote = ServerAddress.isCleartextRemote(remembered)
                    )
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.errors_requestFailed),
                    failureTarget = LoginField.Server
                )
            }
        }
    }
}
