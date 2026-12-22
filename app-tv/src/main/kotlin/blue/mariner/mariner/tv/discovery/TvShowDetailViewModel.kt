package blue.mariner.mariner.tv.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import blue.mariner.mariner.tv.theme.shouldShowTvRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Loading, loaded or error state for TV show detail. */
sealed interface TvShowDetailState {
    data object Loading : TvShowDetailState

    data class Loaded(val detail: TvShowDetailUi) : TvShowDetailState

    data class Error(val message: String) : TvShowDetailState
}

/** Loads TV show detail, credits and seasons with request and session fencing. */
@HiltViewModel
class TvShowDetailViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    private val errorMessages: TvErrorMessages
) : ViewModel() {
    private val mutableState = MutableStateFlow<TvShowDetailState>(TvShowDetailState.Loading)
    val uiState: StateFlow<TvShowDetailState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(TvAccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun load(showId: String) {
        if (showId == currentId && mutableState.value !is TvShowDetailState.Error) return
        currentId = showId
        loadDetail(showId)
    }

    fun retry() {
        val showId = currentId ?: return
        loadDetail(showId)
    }

    private fun loadDetail(showId: String) {
        val operation = ++generation
        loadJob?.cancel()
        mutableState.value = TvShowDetailState.Loading
        if (!TvServerIds.isValid(showId)) {
            mutableState.value = TvShowDetailState.Error(errorMessages.unexpectedMessage())
            return
        }
        loadJob = viewModelScope.launch {
            try {
                val detail = gateway.show(showId)
                if (operation != generation) return@launch
                if (!TvServerIds.isValid(detail.show.id) || detail.show.id != showId) {
                    mutableState.value = TvShowDetailState.Error(errorMessages.unexpectedMessage())
                    return@launch
                }
                val showRatingText = shouldShowTvRatingText(
                    sessionGateway.session.value?.profileKind
                )
                mutableState.value = TvShowDetailState.Loaded(
                    mapper.showDetail(detail, showRatingText)
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = TvShowDetailState.Loading
                } else {
                    mutableState.value = TvShowDetailState.Error(
                        errorMessages.sessionMessage(error)
                    )
                }
            } catch (_: RuntimeException) {
                if (operation == generation) {
                    mutableState.value = TvShowDetailState.Error(errorMessages.unexpectedMessage())
                }
            }
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        currentId = null
        mutableState.value = TvShowDetailState.Loading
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
