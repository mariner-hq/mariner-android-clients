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

/** Loading, loaded or error state for TV item detail. */
sealed interface TvItemDetailState {
    data object Loading : TvItemDetailState

    data class Loaded(val detail: TvItemDetailUi) : TvItemDetailState

    data class Error(val message: String) : TvItemDetailState
}

/** Loads TV item detail with request and session fencing. */
@HiltViewModel
class TvItemDetailViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    private val errorMessages: TvErrorMessages
) : ViewModel() {
    private val mutableState = MutableStateFlow<TvItemDetailState>(TvItemDetailState.Loading)
    val uiState: StateFlow<TvItemDetailState> = mutableState.asStateFlow()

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

    fun load(itemId: String) {
        if (itemId == currentId && mutableState.value !is TvItemDetailState.Error) return
        currentId = itemId
        loadDetail(itemId)
    }

    fun retry() {
        val itemId = currentId ?: return
        loadDetail(itemId)
    }

    private fun loadDetail(itemId: String) {
        val operation = ++generation
        loadJob?.cancel()
        mutableState.value = TvItemDetailState.Loading
        if (!TvServerIds.isValid(itemId)) {
            mutableState.value = TvItemDetailState.Error(errorMessages.unexpectedMessage())
            return
        }
        loadJob = viewModelScope.launch {
            try {
                val detail = gateway.item(itemId)
                if (operation != generation) return@launch
                if (!TvServerIds.isValid(detail.id) || detail.id != itemId) {
                    mutableState.value = TvItemDetailState.Error(errorMessages.unexpectedMessage())
                    return@launch
                }
                val showRatingText = shouldShowTvRatingText(
                    sessionGateway.session.value?.profileKind
                )
                mutableState.value = TvItemDetailState.Loaded(
                    mapper.itemDetail(detail, showRatingText)
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = TvItemDetailState.Loading
                } else {
                    mutableState.value = TvItemDetailState.Error(
                        errorMessages.sessionMessage(error)
                    )
                }
            } catch (_: RuntimeException) {
                if (operation == generation) {
                    mutableState.value = TvItemDetailState.Error(errorMessages.unexpectedMessage())
                }
            }
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        currentId = null
        mutableState.value = TvItemDetailState.Loading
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
