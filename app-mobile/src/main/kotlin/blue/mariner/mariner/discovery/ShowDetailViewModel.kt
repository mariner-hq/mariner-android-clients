package blue.mariner.mariner.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.shouldShowRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Loads show detail, seasons and credits with request fencing. */
@HiltViewModel
class ShowDetailViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val requests = DetailRequests(viewModelScope, sessionGateway, ShowDetailUiState()) {
        it.state is ShowDetailState.Error
    }
    val uiState: StateFlow<ShowDetailUiState> = requests.uiState

    fun load(showId: String) = loadDetail(showId, force = false)

    fun retry() {
        loadDetail(requests.currentId ?: return, force = true)
    }

    private fun loadDetail(showId: String, force: Boolean) {
        requests.load(
            showId,
            force,
            fetch = discoveryGateway::show,
            failure = {
                ShowDetailUiState(ShowDetailState.Error(errorMessages.discoveryMessage(it)))
            }
        ) { detail ->
            val mapped = contentMapper.showDetail(
                detail,
                showRatingText = shouldShowRatingText(sessionGateway.session.value?.profileKind)
            )
            requests.state.value = ShowDetailUiState(ShowDetailState.Loaded(mapped))
        }
    }
}
