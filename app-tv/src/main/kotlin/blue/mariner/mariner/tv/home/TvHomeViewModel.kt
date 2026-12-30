package blue.mariner.mariner.tv.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.playback.TvPlaybackChanges
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.expireSession
import blue.mariner.mariner.tv.session.observeProfileAndOwner
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Loads the TV home feed per account and fences stale or cross-session responses. */
@HiltViewModel
class TvHomeViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: TvHomeMapper,
    private val errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context,
    private val playback: TvPlaybackChanges = TvPlaybackChanges()
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvHomeUiState())
    val uiState: StateFlow<TvHomeUiState> = mutableState.asStateFlow()

    private var observedAccount: SessionSignOutFence? = null
    private var loadJob: Job? = null
    private var loadedThrough: TvPlaybackChanges.Change? = null

    init {
        viewModelScope.launch {
            sessionGateway.observeProfileAndOwner(::onSessionChanged)
        }
    }

    fun refresh() = startLoad()

    fun retry() = startLoad()

    internal suspend fun observePlaybackChanges() {
        playback.changes.collect { change ->
            if (change == null || change.account != observedAccount || change === loadedThrough) {
                return@collect
            }
            // A request started before the final save can still return stale progress.
            loadJob?.join()
            val latest = playback.changes.value ?: return@collect
            if (latest.account == observedAccount && latest !== loadedThrough) startLoad()
        }
    }

    private fun onSessionChanged(session: Session?, account: SessionSignOutFence?) {
        if (account == observedAccount) {
            if (session != null && mutableState.value.displayName != session.effectiveDisplayName) {
                mutableState.update { it.copy(displayName = session.effectiveDisplayName) }
            }
            return
        }
        observedAccount = account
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
        val fence = observedAccount ?: return
        if (fence != sessionGateway.currentSignOutFence()) return
        if (loadJob?.isActive == true) return
        loadedThrough = playback.changes.value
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
            fun isCurrent() = isActive && fence == sessionGateway.currentSignOutFence()
            if (!isCurrent()) return@launch
            try {
                val response = gateway.home()
                if (!isCurrent()) return@launch
                mutableState.update {
                    it.copy(state = TvHomeState.Loaded(mapper.map(response)))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    sessionGateway.expireSession(fence)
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
                if (!isCurrent()) return@launch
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
}
