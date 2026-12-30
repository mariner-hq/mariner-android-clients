package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.offsetPage
import blue.mariner.mariner.core.design.DistinctPages
import blue.mariner.mariner.discovery.DetailRequests.Action
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Loads season detail and its paginated episode list with stale response fencing. */
@HiltViewModel
class SeasonDetailViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val episodePages = DistinctPages(EpisodeUi::id)
    private val requests = DetailRequests(viewModelScope, sessionGateway, SeasonDetailUiState()) {
        it.state is SeasonDetailState.Error
    }
    val uiState: StateFlow<SeasonDetailUiState> = requests.uiState

    fun load(seasonId: String) = loadDetail(seasonId, force = false)

    fun retry() {
        loadDetail(requests.currentId ?: return, force = true)
    }

    private fun loadDetail(seasonId: String, force: Boolean) {
        requests.load(
            seasonId,
            force,
            fetch = discoveryGateway::season,
            failure = {
                SeasonDetailUiState(SeasonDetailState.Error(errorMessages.discoveryMessage(it)))
            }
        ) { detail ->
            val loaded = SeasonDetailState.Loaded(contentMapper.seasonDetail(detail))
            loadEpisodes(loaded, append = false)
        }
    }

    fun retryEpisodes() {
        val loaded = uiState.value.state as? SeasonDetailState.Loaded ?: return
        if (!loaded.isLoadingEpisodes) loadEpisodes(loaded, append = false)
    }

    fun loadMore() {
        val loaded = uiState.value.state as? SeasonDetailState.Loaded ?: return
        if (loaded.episodesError != null || loaded.isLoadingEpisodes) return
        if (!loaded.hasMore || loaded.isLoadingMore) return
        loadEpisodes(loaded, append = true)
    }

    private fun loadEpisodes(loaded: SeasonDetailState.Loaded, append: Boolean) {
        val offset = if (append) loaded.nextOffset else 0
        val idle = loaded.copy(
            isLoadingEpisodes = false,
            isLoadingMore = false,
            episodesError = null,
            loadMoreError = null
        )
        requests.request(
            Action.Episodes,
            start = { current ->
                // Initial load keeps the full-screen progress indicator until page one settles.
                if (current.state is SeasonDetailState.Loading) {
                    current
                } else {
                    SeasonDetailUiState(
                        idle.copy(isLoadingEpisodes = !append, isLoadingMore = append)
                    )
                }
            },
            fetch = { discoveryGateway.seasonItems(it, offset = offset, limit = PAGE_SIZE) },
            failure = {
                val failed = if (append) {
                    idle.copy(
                        loadMoreError = context.getString(R.string.detail_episodesLoadMoreFailed)
                    )
                } else {
                    idle.copy(
                        episodesError = context.getString(R.string.detail_episodesCouldNotLoad)
                    )
                }
                requests.state.value = SeasonDetailUiState(failed)
            }
        ) { page ->
            val paging = page.offsetPage(offset)
            val previous = if (append) loaded.episodes else emptyList()
            val incoming = page.items.map(contentMapper::seasonEpisode)
            requests.state.value = SeasonDetailUiState(
                idle.copy(
                    episodes = episodePages.append(previous, incoming),
                    total = page.total,
                    nextOffset = paging.nextOffsetInt,
                    hasMore = paging.hasMore
                )
            )
        }
    }

    private companion object {
        const val PAGE_SIZE = 24
    }
}

private fun DiscoveryContentMapper.seasonEpisode(item: MediaItem): EpisodeUi {
    val row = episode(item)
    val position = item.positionSeconds?.takeIf { it.isFinite() && it > 0 } ?: return row
    val duration = item.durationSeconds?.takeIf { it.isFinite() && it > 0 } ?: return row
    return row.copy(watchProgress = (position / duration).coerceAtMost(1.0).toFloat())
}
