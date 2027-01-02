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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    private val window = ListingWindow(SeasonDetailState.Loaded::hasMore)
    private val requests = DetailRequests(viewModelScope, sessionGateway, SeasonDetailUiState()) {
        it.state is SeasonDetailState.Error
    }
    val uiState: StateFlow<SeasonDetailUiState> = requests.uiState

    fun load(seasonId: String) {
        val loaded = uiState.value.state as? SeasonDetailState.Loaded
        if (seasonId != requests.currentId || loaded == null) {
            loadDetail(seasonId, force = false)
        } else if (window.stale &&
            !loaded.isRefreshing &&
            !loaded.isLoadingEpisodes &&
            !loaded.isLoadingMore &&
            loaded.refreshError == null &&
            loaded.loadMoreError == null &&
            loaded.episodesError == null
        ) {
            loadEpisodes(loaded, append = false, refreshing = true)
        }
    }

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
        if (!loaded.isLoadingEpisodes && !loaded.isRefreshing) {
            loadEpisodes(loaded, append = false, refreshing = loaded.refreshError != null)
        }
    }

    internal fun refreshProgress(played: Set<String>) {
        if (played.isEmpty()) return
        val loaded = uiState.value.state as? SeasonDetailState.Loaded ?: return
        loaded.episodes.filter { it.id in played }.map { it.pageOffset }.distinct()
            .forEach(::refreshPageProgress)
    }

    private fun refreshPageProgress(offset: Int) {
        requests.request(
            Action.Progress(offset),
            start = { it },
            fetch = { discoveryGateway.seasonItems(it, offset, PAGE_SIZE) },
            // A failed background read leaves the last known progress and paging intact.
            failure = { Unit }
        ) { page ->
            val current = uiState.value.state as? SeasonDetailState.Loaded ?: return@request
            val items = page.items.associateBy { it.id }
            val updated = current.episodes.map { episode ->
                val item = items[episode.id]
                if (episode.pageOffset == offset && item != null) {
                    episode.copy(watchProgress = item.watchProgress())
                } else {
                    episode
                }
            }
            requests.state.value = SeasonDetailUiState(current.copy(episodes = updated))
        }
    }

    fun loadMore() {
        val loaded = uiState.value.state as? SeasonDetailState.Loaded ?: return
        if (loaded.episodesError != null || loaded.isLoadingEpisodes) return
        if (loaded.isRefreshing || loaded.refreshError != null) return
        if (!loaded.hasMore || loaded.isLoadingMore) return
        loadEpisodes(loaded, append = true)
    }

    private fun loadEpisodes(
        loaded: SeasonDetailState.Loaded,
        append: Boolean,
        refreshing: Boolean = false
    ) {
        val idle = loaded.copy(
            isRefreshing = false,
            refreshError = null,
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
                } else if (refreshing) {
                    SeasonDetailUiState(idle.copy(isRefreshing = true))
                } else {
                    SeasonDetailUiState(
                        idle.copy(isLoadingEpisodes = !append, isLoadingMore = append)
                    )
                }
            },
            fetch = { id ->
                val ensureCurrent: suspend () -> Unit = {
                    currentCoroutineContext().ensureActive()
                    if (requests.currentId != id) throw CancellationException("Season changed")
                }
                window.read(ensureCurrent, idle.takeIf { append }, refreshing) { prefix ->
                    val offset = prefix?.nextOffset ?: 0
                    val page = discoveryGateway.seasonItems(id, offset, PAGE_SIZE)
                    ensureCurrent()
                    val progress = page.offsetPage(offset)
                    progress.requireOffset(offset.toLong())
                    // A concurrent playback update may have changed the retained prefix.
                    val previous = if (append) {
                        (uiState.value.state as? SeasonDetailState.Loaded)?.episodes
                    } else {
                        prefix?.episodes
                    }
                    val incoming = page.items.map { item ->
                        contentMapper.episode(item).copy(
                            watchProgress = item.watchProgress(),
                            pageOffset = offset
                        )
                    }
                    idle.copy(
                        episodes = episodePages.append(previous.orEmpty(), incoming),
                        total = page.total,
                        nextOffset = progress.nextOffsetInt,
                        hasMore = progress.hasMore
                    )
                }
            },
            failure = {
                val failed = if (refreshing) {
                    idle.copy(
                        refreshError = context.getString(R.string.detail_episodesCouldNotLoad)
                    )
                } else if (append) {
                    idle.copy(
                        loadMoreError = context.getString(R.string.detail_episodesLoadMoreFailed)
                    )
                } else {
                    idle.copy(
                        episodesError = context.getString(R.string.detail_episodesCouldNotLoad)
                    )
                }
                val current = uiState.value.state as? SeasonDetailState.Loaded
                requests.state.value = SeasonDetailUiState(
                    failed.copy(episodes = current?.episodes ?: failed.episodes)
                )
            }
        ) { result ->
            requests.state.value = SeasonDetailUiState(result)
        }
    }

    private companion object {
        const val PAGE_SIZE = 24
    }
}

private fun MediaItem.watchProgress(): Float? {
    val position = positionSeconds?.takeIf { it.isFinite() && it > 0 } ?: return null
    val duration = durationSeconds?.takeIf { it.isFinite() && it > 0 } ?: return null
    return (position / duration).coerceAtMost(1.0).toFloat()
}
