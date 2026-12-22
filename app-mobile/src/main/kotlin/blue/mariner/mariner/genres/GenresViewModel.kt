package blue.mariner.mariner.genres

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Loads the localized genre list with refresh, retry and session fencing. */
@HiltViewModel
class GenresViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(GenresUiState())
    val uiState: StateFlow<GenresUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var loadJob: Job? = null
    private var unauthorizedHandled = false

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun load() = startLoad(resetContent = true)

    fun retry() = startLoad(resetContent = true)

    fun refresh() = startLoad(resetContent = false)

    private fun startLoad(resetContent: Boolean) {
        val operation = ++generation
        loadJob?.cancel()
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? GenresState.Loaded
        }
        if (previous != null) {
            mutableState.value = GenresUiState(
                state = previous.copy(isRefreshing = true, refreshError = null)
            )
        } else {
            mutableState.value = GenresUiState(state = GenresState.Loading)
        }
        loadJob = viewModelScope.launch {
            try {
                val genres = breadthGateway.genres()
                if (operation != generation) return@launch
                mutableState.value = GenresUiState(
                    state = GenresState.Loaded(genres = genres.map(mapper::genre))
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
                        mutableState.value = GenresUiState(state = GenresState.Loading)
                    }
                    previous != null -> {
                        mutableState.value = GenresUiState(
                            state = previous.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.genres_refreshFailed)
                            )
                        )
                    }
                    else -> {
                        mutableState.value = GenresUiState(
                            state = GenresState.Error(errorMessages.discoveryMessage(error))
                        )
                    }
                }
            }
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        unauthorizedHandled = false
        mutableState.value = GenresUiState()
    }

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }
}
