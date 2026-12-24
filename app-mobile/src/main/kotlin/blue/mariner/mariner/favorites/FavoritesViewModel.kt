package blue.mariner.mariner.favorites

import android.content.Context
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryListingViewModel
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.browsePage
import blue.mariner.mariner.discovery.firstDistinctEntries
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Paginated favorites listing with filter/sort, fenced removal and session resets. */
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    discoveryGateway: blue.mariner.mariner.discovery.DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    mapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        contentMapper,
        GenreLabels(context)
    )
) : DiscoveryListingViewModel<FavoritesUiState>(
    initial = FavoritesUiState(),
    queryOf = { it.query },
    withQuery = { state, query -> state.copy(query = query) },
    sessionGateway = sessionGateway,
    breadthGateway = breadthGateway,
    discoveryGateway = discoveryGateway,
    mapper = mapper,
    context = context
) {
    private var generation: Long = 0L
    private var pagingGeneration: Long = 0L
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        observeListing(::resetForSessionChange)
    }

    override fun reloadQuery() = startFirstPage(resetContent = true)

    fun load() = startFirstPage(resetContent = true)

    fun retry() = startFirstPage(resetContent = true)

    fun refresh() = startFirstPage(resetContent = false)

    fun loadMore() {
        val loaded = mutableState.value.state as? FavoritesState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val pagingOperation = pagingGeneration
        val requestedOffset = loaded.nextOffset
        val cursor = loaded.nextCursor
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(
                state = loaded.copy(isLoadingMore = true, loadMoreError = null)
            )
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.browseFavorites(
                    browseRequest(cursor = cursor, offset = requestedOffset.toLong())
                )
                if (operation != generation || pagingOperation != pagingGeneration) {
                    return@launch
                }
                if (mutableState.value.state !is FavoritesState.Loaded) return@launch
                val newEntries = page.items.map(contentMapper::mediaItemEntry)
                val pageResult = page.browsePage(requestedOffset.toLong())
                mutableState.update { state ->
                    val latest = state.state as? FavoritesState.Loaded ?: return@update state
                    state.copy(
                        state = latest.copy(
                            entries = latest.entries.appendDistinctEntries(newEntries),
                            total = page.total,
                            nextOffset = pageResult.nextOffsetInt,
                            hasMore = pageResult.hasMore,
                            offset = pageResult.offset,
                            nextCursor = pageResult.nextCursor,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation || pagingOperation != pagingGeneration) return@launch
                handleFailure(error) {
                    val latest = mutableState.value.state as? FavoritesState.Loaded
                        ?: return@handleFailure
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.favorites_loadMoreFailed)
                    }
                    mutableState.update { state ->
                        state.copy(
                            state = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = message
                            )
                        )
                    }
                }
            }
        }
    }

    fun removeFavorite(itemId: String) {
        if (itemId.isBlank()) return
        if (mutableState.value.state !is FavoritesState.Loaded) return
        if (mutableState.value.busyItemIds.contains(itemId)) return
        val operation = generation
        val account = currentAccount()
        mutableState.update { state ->
            state.copy(
                busyItemIds = state.busyItemIds + itemId,
                itemErrors = state.itemErrors - itemId
            )
        }
        viewModelScope.launch {
            try {
                breadthGateway.removeFavorite(itemId)
                if (!isCurrent(operation, account)) return@launch
                val snapshot = mutableState.value.state as? FavoritesState.Loaded
                if (snapshot == null) {
                    mutableState.update { state ->
                        state.copy(
                            busyItemIds = state.busyItemIds - itemId,
                            itemErrors = state.itemErrors - itemId
                        )
                    }
                    return@launch
                }
                val removedFromSnapshot = snapshot.entries.any { it.id == itemId }
                if (removedFromSnapshot) {
                    pagingGeneration += 1
                    loadMoreJob?.cancel()
                    loadMoreJob = null
                }
                mutableState.update { state ->
                    val latest = state.state as? FavoritesState.Loaded ?: return@update state
                    val remaining = latest.entries.filterNot { it.id == itemId }
                    val removed = latest.entries.size != remaining.size
                    val total = if (removed) {
                        (latest.total - 1).coerceAtLeast(0)
                    } else {
                        latest.total
                    }
                    val nextOffset = if (removed) {
                        (latest.nextOffset - 1).coerceAtLeast(0)
                    } else {
                        latest.nextOffset
                    }
                    state.copy(
                        state = latest.copy(
                            entries = remaining,
                            total = total,
                            nextOffset = nextOffset,
                            hasMore = if (removed) {
                                latest.nextCursor != null || nextOffset.toLong() < total
                            } else {
                                latest.hasMore
                            },
                            isLoadingMore = if (removed) false else latest.isLoadingMore,
                            loadMoreError = if (removed) null else latest.loadMoreError
                        ),
                        busyItemIds = state.busyItemIds - itemId,
                        itemErrors = state.itemErrors - itemId
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                handleFailure(error) {
                    if (!isCurrent(operation, account)) return@handleFailure
                    mutableState.update { state ->
                        val message = if (error is MarinerError.Unauthorized) {
                            null
                        } else {
                            context.getString(R.string.favorites_removeFailed)
                        }
                        state.copy(
                            busyItemIds = state.busyItemIds - itemId,
                            itemErrors = if (message != null) {
                                state.itemErrors + (itemId to message)
                            } else {
                                state.itemErrors
                            }
                        )
                    }
                }
            }
        }
    }

    private fun browseRequest(cursor: String?, offset: Long): BrowseRequest {
        val query = mutableState.value.query
        return BrowseRequest(
            scope = BrowseScope(kind = SCOPE_KIND),
            sorts = query.sort.tokens,
            cursor = cursor,
            offset = if (cursor == null) offset else null,
            limit = PAGE_SIZE,
            filter = filterController.appliedFilter.compiledFilter
        )
    }

    private fun startFirstPage(resetContent: Boolean) {
        val operation = ++generation
        pagingGeneration += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val query = mutableState.value.query
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? FavoritesState.Loaded
        }
        if (previous != null) {
            mutableState.update {
                it.copy(
                    state = previous.copy(
                        isRefreshing = true,
                        refreshError = null,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                )
            }
        } else {
            mutableState.value = FavoritesUiState(state = FavoritesState.Loading, query = query)
        }
        loadJob = viewModelScope.launch {
            try {
                val page = breadthGateway.browseFavorites(
                    browseRequest(cursor = null, offset = 0L)
                )
                if (operation != generation) return@launch
                val pageResult = page.browsePage(requestedOffset = 0)
                val entries = page.items.map(contentMapper::mediaItemEntry)
                    .firstDistinctEntries()
                mutableState.update {
                    it.copy(
                        state = FavoritesState.Loaded(
                            entries = entries,
                            total = page.total,
                            nextOffset = pageResult.nextOffsetInt,
                            hasMore = pageResult.hasMore,
                            offset = pageResult.offset,
                            nextCursor = pageResult.nextCursor
                        ),
                        busyItemIds = emptySet(),
                        itemErrors = emptyMap()
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.value = FavoritesUiState(
                        state = FavoritesState.Loading,
                        query = query
                    )
                } else if (previous != null) {
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.favorites_refreshFailed)
                    }
                    mutableState.update {
                        val latest = it.state as? FavoritesState.Loaded ?: previous
                        it.copy(
                            state = latest.copy(
                                isRefreshing = false,
                                refreshError = message,
                                isLoadingMore = false,
                                loadMoreError = null
                            )
                        )
                    }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            state = FavoritesState.Error(
                                errorMessages.discoveryListingMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun isInvalidQuery(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode == 422

    private suspend fun handleFailure(error: MarinerError, onOther: () -> Unit) {
        if (error is MarinerError.Unauthorized) {
            handleUnauthorizedOnce()
        } else {
            onOther()
        }
    }

    private fun isCurrent(operation: Long, account: AccountIdentity?): Boolean =
        operation == generation && currentAccount() == account

    private fun resetForSessionChange() {
        generation += 1
        pagingGeneration += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        mutableState.value = FavoritesUiState()
    }

    private companion object {
        const val SCOPE_KIND = "favorites"
        const val PAGE_SIZE = 20L
    }
}
