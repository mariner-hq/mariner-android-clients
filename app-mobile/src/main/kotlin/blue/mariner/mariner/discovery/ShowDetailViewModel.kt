package blue.mariner.mariner.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.shouldShowRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Loads show detail, seasons and credits with request fencing. */
@HiltViewModel
class ShowDetailViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val mutableState = MutableStateFlow(ShowDetailUiState())
    val uiState: StateFlow<ShowDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
    private var loadJob: Job? = null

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

    fun load(showId: String) {
        if (showId == currentId && mutableState.value.state !is ShowDetailState.Error) return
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
        mutableState.value = ShowDetailUiState(ShowDetailState.Loading)
        loadJob = viewModelScope.launch {
            try {
                val detail = discoveryGateway.show(showId)
                if (operation != generation) return@launch
                mutableState.value = ShowDetailUiState(
                    ShowDetailState.Loaded(
                        contentMapper.showDetail(
                            detail,
                            showRatingText = shouldShowRatingText(
                                sessionGateway.session.value?.profileKind
                            )
                        )
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = ShowDetailUiState(ShowDetailState.Loading)
                } else {
                    mutableState.value = ShowDetailUiState(
                        ShowDetailState.Error(errorMessages.discoveryMessage(error))
                    )
                }
            }
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        currentId = null
        mutableState.value = ShowDetailUiState()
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
