package blue.mariner.mariner.tv.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.windowPage
import blue.mariner.mariner.core.design.DistinctPages
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Loading, loaded with paged episodes or error state for TV season detail. */
sealed interface TvSeasonDetailState {
    data object Loading : TvSeasonDetailState

    data class Loaded(
        val detail: TvSeasonDetailUi,
        val episodes: List<TvEpisodeUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isLoadingEpisodes: Boolean = false,
        val episodesError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : TvSeasonDetailState

    data class Error(val message: String) : TvSeasonDetailState
}

/** Loads TV season metadata and paginated episodes with stale response fencing. */
@HiltViewModel
class TvSeasonDetailViewModel @Inject constructor(
    private val gateway: TvGateway,
    sessionGateway: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val episodePages = DistinctPages(TvEpisodeUi::id)
    private val loader = TvDetailLoader<TvSeasonDetailState>(
        scope = viewModelScope,
        session = sessionGateway,
        messages = errorMessages,
        loading = TvSeasonDetailState.Loading,
        error = TvSeasonDetailState::Error,
        fetch = { id ->
            val detail = gateway.season(id)
            if (detail.season.id != id || !TvServerIds.isValid(detail.show.id)) {
                null
            } else {
                TvSeasonDetailState.Loaded(mapper.seasonDetail(detail), isLoadingEpisodes = true)
            }
        },
        onLoaded = { loadEpisodes(append = false) }
    )
    val uiState = loader.uiState

    fun load(seasonId: String) =
        loader.load(seasonId, failed = uiState.value is TvSeasonDetailState.Error)

    fun retry() = loader.retry()

    fun retryEpisodes() {
        val loaded = uiState.value as? TvSeasonDetailState.Loaded ?: return
        if (!loaded.isLoadingEpisodes) loadEpisodes(append = false)
    }

    fun loadMore() {
        val loaded = uiState.value as? TvSeasonDetailState.Loaded ?: return
        if (loaded.episodesError != null || loaded.isLoadingEpisodes) return
        if (loaded.hasMore && !loaded.isLoadingMore) loadEpisodes(append = true)
    }

    private fun loadEpisodes(append: Boolean) {
        val loaded = uiState.value as? TvSeasonDetailState.Loaded ?: return
        val offset = if (append) loaded.nextOffset else 0
        val settled = loaded.copy(
            isLoadingEpisodes = false,
            isLoadingMore = false,
            episodesError = null,
            loadMoreError = null
        )
        loader.replace(
            pending = settled.copy(isLoadingEpisodes = !append, isLoadingMore = append),
            failure = {
                if (append) {
                    settled.copy(
                        loadMoreError = context.getString(R.string.tvDetail_episodesLoadMoreFailed)
                    )
                } else {
                    settled.copy(
                        episodesError = context.getString(R.string.tvDetail_episodesCouldNotLoad)
                    )
                }
            },
            fetch = { id ->
                val page = gateway.seasonItems(id, offset, PAGE_SIZE)
                val window = page.windowPage(offset)
                val incoming = page.items.filter { TvServerIds.isValid(it.id) }.map(mapper::episode)
                settled.copy(
                    episodes = episodePages.append(
                        if (append) loaded.episodes else emptyList(),
                        incoming
                    ),
                    total = page.total,
                    nextOffset = window.nextOffsetInt,
                    hasMore = window.hasMore && window.nextOffsetInt > offset
                )
            }
        )
    }

    private companion object {
        const val PAGE_SIZE = 24
    }
}
