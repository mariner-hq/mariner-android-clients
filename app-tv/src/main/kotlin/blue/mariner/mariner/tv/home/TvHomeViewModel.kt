package blue.mariner.mariner.tv.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads the TV home feed per account and fences stale or cross-session responses. */
@HiltViewModel
class TvHomeViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: TvHomeMapper,
    private val errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvHomeUiState())
    val uiState: StateFlow<TvHomeUiState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? = null
    private var generation: Long = 0L
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session -> onSessionChanged(session) }
        }
    }

    fun refresh() = startLoad()

    fun retry() = startLoad()

    private fun onSessionChanged(session: Session?) {
        val account = session?.let(TvAccountIdentity::from)
        if (account == observedAccount) {
            if (session != null && mutableState.value.displayName != session.effectiveDisplayName) {
                mutableState.update { it.copy(displayName = session.effectiveDisplayName) }
            }
            return
        }
        observedAccount = account
        generation += 1
        loadJob?.cancel()
        loadJob = null
        if (session == null) {
            mutableState.value = TvHomeUiState()
            return
        }
        mutableState.value = TvHomeUiState(
            displayName = session.effectiveDisplayName,
            state = TvHomeState.Loading
        )
        startLoad()
    }

    private fun startLoad() {
        if (observedAccount == null) return
        if (loadJob?.isActive == true) return
        val operation = ++generation
        loadJob?.cancel()
        val previous = mutableState.value.state
        val loaded = previous as? TvHomeState.Loaded
        if (loaded != null) {
            mutableState.update {
                it.copy(state = loaded.copy(isRefreshing = true, refreshError = null))
            }
        } else {
            mutableState.update { it.copy(state = TvHomeState.Loading) }
        }
        loadJob = viewModelScope.launch {
            try {
                val response = gateway.home()
                if (operation != generation) return@launch
                mutableState.update {
                    it.copy(state = TvHomeState.Loaded(mapper.map(response)))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    return@launch
                }
                if (loaded != null) {
                    mutableState.update {
                        it.copy(
                            state = loaded.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.tvHome_refreshFailed)
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(state = TvHomeState.Error(errorMessages.sessionMessage(error)))
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != generation) return@launch
                if (loaded != null) {
                    mutableState.update {
                        it.copy(
                            state = loaded.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.tvHome_refreshFailed)
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(state = TvHomeState.Error(errorMessages.unexpectedMessage()))
                    }
                }
            }
        }
    }

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
}
