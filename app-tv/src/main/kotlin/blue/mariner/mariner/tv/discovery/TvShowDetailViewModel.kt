package blue.mariner.mariner.tv.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.theme.shouldShowTvRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Loading, loaded or error state for TV show detail. */
sealed interface TvShowDetailState {
    data object Loading : TvShowDetailState

    data class Loaded(val detail: TvShowDetailUi) : TvShowDetailState

    data class Error(val message: String) : TvShowDetailState
}

/** Loads TV show detail, credits and seasons with request and session fencing. */
@HiltViewModel
class TvShowDetailViewModel @Inject constructor(
    gateway: TvGateway,
    sessionGateway: SessionGateway,
    mapper: TvDiscoveryMapper,
    errorMessages: TvErrorMessages
) : ViewModel() {
    private val loader = TvDetailLoader<TvShowDetailState>(
        scope = viewModelScope,
        session = sessionGateway,
        messages = errorMessages,
        loading = TvShowDetailState.Loading,
        error = TvShowDetailState::Error,
        fetch = { id ->
            val detail = gateway.show(id)
            if (detail.show.id != id) {
                null
            } else {
                val ratings = shouldShowTvRatingText(sessionGateway.session.value?.profileKind)
                TvShowDetailState.Loaded(mapper.showDetail(detail, ratings))
            }
        }
    )
    val uiState = loader.uiState

    fun load(showId: String) =
        loader.load(showId, failed = uiState.value is TvShowDetailState.Error)

    fun retry() = loader.retry()
}
