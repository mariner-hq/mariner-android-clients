package blue.mariner.mariner.tv.login

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.session.SessionGateway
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

/** Owns the TV login form, validation, remembered address and typed error mapping. */
@HiltViewModel
class TvLoginViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val serverAddressPreferences: ServerAddressPreferences,
    @ApplicationContext private val context: Context,
    private val errorMessages: TvErrorMessages
) : ViewModel() {
    private val state = MutableStateFlow(TvLoginUiState())
    val uiState: StateFlow<TvLoginUiState> = state.asStateFlow()

    init {
        viewModelScope.launch { loadRememberedAddress() }
    }

    fun onServerAddressChange(value: String) {
        state.update {
            val clearPassword = TvLoginFlow.shouldClearPasswordOnServerChange(
                previous = it.serverAddress,
                next = value
            )
            it.copy(
                serverAddress = value,
                password = if (clearPassword) "" else it.password,
                errorMessage = null,
                errorTarget = null,
                noticeMessage = null,
                isCleartextRemote = ServerAddress.isCleartextRemote(value)
            )
        }
    }

    /**
     * Validates the typed server address with the shared address rules before
     * credentials are shown. Returns true when the flow may advance.
     */
    fun continueFromServer(): Boolean {
        val current = state.value
        if (current.isSubmitting) return false
        if (!TvLoginFlow.isValidServerAddress(current.serverAddress)) {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.tvLogin_invalidServer),
                    errorTarget = TvLoginField.Server,
                    noticeMessage = null
                )
            }
            return false
        }
        if (current.errorMessage != null || current.errorTarget != null) {
            state.update { it.copy(errorMessage = null, errorTarget = null) }
        }
        return true
    }

    fun onUsernameChange(value: String) {
        state.update {
            it.copy(
                username = value,
                errorMessage = null,
                errorTarget = null,
                noticeMessage = null
            )
        }
    }

    fun onPasswordChange(value: String) {
        state.update {
            it.copy(
                password = value,
                errorMessage = null,
                errorTarget = null,
                noticeMessage = null
            )
        }
    }

    fun submit() {
        val current = state.value
        if (current.isSubmitting) return
        val serverAddress = current.serverAddress.trim()
        val username = current.username.trim()
        val password = current.password
        if (serverAddress.isEmpty() || username.isEmpty() || password.isEmpty()) {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.tvLogin_missingFields),
                    errorTarget = TvLoginFlow.validationFailureTarget(
                        serverAddress = current.serverAddress,
                        username = current.username,
                        password = current.password
                    ),
                    noticeMessage = null
                )
            }
            return
        }
        if (!TvLoginFlow.isValidServerAddress(serverAddress)) {
            state.update {
                it.copy(
                    errorMessage = context.getString(R.string.tvLogin_invalidServer),
                    errorTarget = TvLoginField.Server,
                    noticeMessage = null
                )
            }
            return
        }
        state.update {
            it.copy(
                isSubmitting = true,
                errorMessage = null,
                errorTarget = null,
                noticeMessage = null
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
                        errorTarget = null,
                        noticeMessage = null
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
                            errorTarget = null,
                            noticeMessage = context.getString(R.string.tvLogin_sessionExpired)
                        )
                    }
                } else {
                    state.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = errorMessages.loginMessage(error),
                            errorTarget = TvLoginFlow.failureTarget(error),
                            noticeMessage = null
                        )
                    }
                }
            } catch (_: SessionStorageException) {
                state.update {
                    it.copy(
                        isSubmitting = false,
                        password = "",
                        errorMessage = null,
                        errorTarget = null,
                        noticeMessage = context.getString(R.string.tvLogin_sessionNotSaved)
                    )
                }
            } catch (_: IllegalArgumentException) {
                state.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = context.getString(R.string.tvLogin_missingFields),
                        errorTarget = TvLoginFlow.validationFailureTarget(
                            serverAddress = it.serverAddress,
                            username = it.username,
                            password = it.password
                        ),
                        noticeMessage = null
                    )
                }
            }
        }
    }

    private suspend fun loadRememberedAddress() {
        try {
            val remembered = serverAddressPreferences.restore() ?: return
            if (state.value.serverAddress.isEmpty()) {
                state.update {
                    it.copy(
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
                    errorMessage = context.getString(R.string.tvErrors_requestFailed),
                    errorTarget = TvLoginField.Server
                )
            }
        }
    }
}
