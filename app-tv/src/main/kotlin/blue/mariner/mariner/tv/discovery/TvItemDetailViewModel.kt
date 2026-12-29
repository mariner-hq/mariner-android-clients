package blue.mariner.mariner.tv.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.theme.shouldShowTvRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Loading, loaded or error state for TV item detail. */
sealed interface TvItemDetailState {
    data object Loading : TvItemDetailState

    data class Loaded(val detail: TvItemDetailUi) : TvItemDetailState

    data class Error(val message: String) : TvItemDetailState
}

/** Loads TV item detail with request and session fencing. */
@HiltViewModel
class TvItemDetailViewModel @Inject constructor(
    gateway: TvGateway,
    sessionGateway: SessionGateway,
    mapper: TvDiscoveryMapper,
    errorMessages: TvErrorMessages
) : ViewModel() {
    private val loader = TvDetailLoader<TvItemDetailState>(
        scope = viewModelScope,
        session = sessionGateway,
        messages = errorMessages,
        loading = TvItemDetailState.Loading,
        error = TvItemDetailState::Error,
        fetch = { id ->
            val detail = gateway.item(id)
            if (detail.id != id) {
                null
            } else {
                val ratings = shouldShowTvRatingText(sessionGateway.session.value?.profileKind)
                TvItemDetailState.Loaded(mapper.itemDetail(detail, ratings))
            }
        }
    )
    val uiState = loader.uiState

    fun load(itemId: String) =
        loader.load(itemId, failed = uiState.value is TvItemDetailState.Error)

    fun retry() = loader.retry()
}
