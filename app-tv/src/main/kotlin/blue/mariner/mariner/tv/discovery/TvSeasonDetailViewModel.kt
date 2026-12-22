package blue.mariner.mariner.tv.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    private val sessionGateway: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    private val errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow<TvSeasonDetailState>(TvSeasonDetailState.Loading)
    val uiState: StateFlow<TvSeasonDetailState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
    private var loadJob: Job? = null
    private var episodesJob: Job? = null
    private var loadMoreJob: Job? = null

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

    fun load(seasonId: String) {
        if (seasonId == currentId && mutableState.value !is TvSeasonDetailState.Error) return
        currentId = seasonId
        loadDetail(seasonId)
    }

    fun retry() {
        val seasonId = currentId ?: return
        loadDetail(seasonId)
    }

    fun retryEpisodes() {
        val seasonId = currentId ?: return
        val loaded = mutableState.value as? TvSeasonDetailState.Loaded ?: return
        if (loaded.isLoadingEpisodes) return
        val operation = ++generation
        episodesJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        mutableState.value = loaded.copy(isLoadingEpisodes = true, episodesError = null)
        episodesJob = viewModelScope.launch {
            try {
                val page = gateway.seasonItems(seasonId, offset = 0, limit = PAGE_SIZE)
                if (operation != generation) return@launch
                val current = mutableState.value as? TvSeasonDetailState.Loaded ?: return@launch
                val pageState = episodePageState(page, requestedOffset = 0)
                mutableState.value = current.copy(
                    episodes = mapEpisodes(page.items),
                    total = page.total,
                    nextOffset = pageState.nextOffset,
                    hasMore = pageState.hasMore,
                    isLoadingEpisodes = false,
                    episodesError = null,
                    loadMoreError = null
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = TvSeasonDetailState.Loading
                } else {
                    val current = mutableState.value as? TvSeasonDetailState.Loaded ?: return@launch
                    mutableState.value = current.copy(
                        isLoadingEpisodes = false,
                        episodesError = context.getString(R.string.tvDetail_episodesCouldNotLoad)
                    )
                }
            } catch (_: RuntimeException) {
                if (operation != generation) return@launch
                val current = mutableState.value as? TvSeasonDetailState.Loaded ?: return@launch
                mutableState.value = current.copy(
                    isLoadingEpisodes = false,
                    episodesError = context.getString(R.string.tvDetail_episodesCouldNotLoad)
                )
            }
        }
    }

    fun loadMore() {
        val seasonId = currentId ?: return
        val loaded = mutableState.value as? TvSeasonDetailState.Loaded ?: return
        if (loaded.episodesError != null || loaded.isLoadingEpisodes) return
        if (!loaded.hasMore || loaded.isLoadingMore) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.value = loaded.copy(isLoadingMore = true, loadMoreError = null)
        loadMoreJob = viewModelScope.launch {
            try {
                val page = gateway.seasonItems(seasonId, requestedOffset, PAGE_SIZE)
                if (operation != generation) return@launch
                val current = mutableState.value as? TvSeasonDetailState.Loaded ?: return@launch
                val pageState = episodePageState(page, requestedOffset)
                val knownIds = current.episodes.mapTo(HashSet()) { it.id }
                val appended = mapEpisodes(page.items).filter { knownIds.add(it.id) }
                mutableState.update {
                    val latest = it as? TvSeasonDetailState.Loaded ?: return@update it
                    latest.copy(
                        episodes = latest.episodes + appended,
                        total = page.total,
                        nextOffset = pageState.nextOffset,
                        hasMore = pageState.hasMore,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = TvSeasonDetailState.Loading
                } else {
                    mutableState.update {
                        val latest = it as? TvSeasonDetailState.Loaded ?: return@update it
                        latest.copy(
                            isLoadingMore = false,
                            loadMoreError = context.getString(
                                R.string.tvDetail_episodesLoadMoreFailed
                            )
                        )
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != generation) return@launch
                mutableState.update {
                    val latest = it as? TvSeasonDetailState.Loaded ?: return@update it
                    latest.copy(
                        isLoadingMore = false,
                        loadMoreError = context.getString(
                            R.string.tvDetail_episodesLoadMoreFailed
                        )
                    )
                }
            }
        }
    }

    private fun loadDetail(seasonId: String) {
        val operation = ++generation
        loadJob?.cancel()
        episodesJob?.cancel()
        loadMoreJob?.cancel()
        episodesJob = null
        loadMoreJob = null
        mutableState.value = TvSeasonDetailState.Loading
        if (!TvServerIds.isValid(seasonId)) {
            mutableState.value = TvSeasonDetailState.Error(errorMessages.unexpectedMessage())
            return
        }
        loadJob = viewModelScope.launch {
            val detail = try {
                gateway.season(seasonId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = TvSeasonDetailState.Loading
                } else {
                    mutableState.value = TvSeasonDetailState.Error(
                        errorMessages.sessionMessage(error)
                    )
                }
                return@launch
            } catch (_: RuntimeException) {
                if (operation == generation) {
                    mutableState.value =
                        TvSeasonDetailState.Error(errorMessages.unexpectedMessage())
                }
                return@launch
            }
            if (operation != generation) return@launch
            if (!TvServerIds.isValid(detail.season.id) ||
                detail.season.id != seasonId ||
                !TvServerIds.isValid(detail.show.id)
            ) {
                mutableState.value = TvSeasonDetailState.Error(errorMessages.unexpectedMessage())
                return@launch
            }
            val mapped = mapper.seasonDetail(detail)
            mutableState.value = TvSeasonDetailState.Loaded(
                detail = mapped,
                isLoadingEpisodes = true
            )
            try {
                val page = gateway.seasonItems(seasonId, offset = 0, limit = PAGE_SIZE)
                if (operation != generation) return@launch
                val pageState = episodePageState(page, requestedOffset = 0)
                mutableState.value = TvSeasonDetailState.Loaded(
                    detail = mapped,
                    episodes = mapEpisodes(page.items),
                    total = page.total,
                    nextOffset = pageState.nextOffset,
                    hasMore = pageState.hasMore,
                    isLoadingEpisodes = false
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = TvSeasonDetailState.Loading
                } else {
                    mutableState.value = TvSeasonDetailState.Loaded(
                        detail = mapped,
                        isLoadingEpisodes = false,
                        episodesError = context.getString(R.string.tvDetail_episodesCouldNotLoad)
                    )
                }
            } catch (_: RuntimeException) {
                if (operation != generation) return@launch
                mutableState.value = TvSeasonDetailState.Loaded(
                    detail = mapped,
                    isLoadingEpisodes = false,
                    episodesError = context.getString(R.string.tvDetail_episodesCouldNotLoad)
                )
            }
        }
    }

    private fun mapEpisodes(items: List<MediaItem>): List<TvEpisodeUi> =
        items.filter { TvServerIds.isValid(it.id) }
            .map(mapper::episode)
            .distinctBy { it.id }

    private fun episodePageState(page: PaginatedMediaItems, requestedOffset: Int): PageState {
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
            page.offset
        } else {
            requestedOffset.toLong()
        }
        val span = if (page.limit > 0) page.limit else page.items.size.toLong()
        val nextOffsetLong = returnedOffset + span
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = page.items.isNotEmpty() && nextOffsetLong < page.total
        return PageState(nextOffset = nextOffset, hasMore = hasMore)
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        episodesJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        episodesJob = null
        loadMoreJob = null
        currentId = null
        mutableState.value = TvSeasonDetailState.Loading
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

    private data class PageState(val nextOffset: Int, val hasMore: Boolean)

    private companion object {
        const val PAGE_SIZE = 24
    }
}
