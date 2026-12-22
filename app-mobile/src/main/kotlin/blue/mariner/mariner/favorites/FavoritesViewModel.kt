package blue.mariner.mariner.favorites

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryFilterController
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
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

/** Paginated favorites listing with filter/sort, fenced removal and session resets. */
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val discoveryGateway: blue.mariner.mariner.discovery.DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    private val mapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        contentMapper,
        GenreLabels(context)
    )
) : ViewModel() {
    private val mutableState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var pagingGeneration: Long = 0L
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var unauthorizedHandled = false

    private val filterController = DiscoveryFilterController(
        scope = viewModelScope,
        mapper = mapper,
        breadthGateway = breadthGateway,
        discoveryGateway = discoveryGateway,
        failureMessage = context.getString(R.string.smartPlaylists_rulePersonSearchFailed),
        lookupFailureMessage = context.getString(R.string.browse_lookupFailed),
        currentAccount = ::currentAccount,
        onUnauthorized = ::handleUnauthorizedOnce
    )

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
        viewModelScope.launch {
            filterController.ui.collect { filterUi ->
                mutableState.update { state ->
                    state.copy(query = state.query.copy(filter = filterUi))
                }
            }
        }
    }

    fun load() = startFirstPage(resetContent = true)

    fun retry() = startFirstPage(resetContent = true)

    fun refresh() = startFirstPage(resetContent = false)

    fun openFilters() = filterController.openSheet()

    fun closeFilters() = filterController.closeSheet()

    fun clearFilterSheet() = filterController.clearSheet()

    fun applyFilter() {
        if (filterController.applySheet()) startFirstPage(resetContent = true)
    }

    fun clearFilters() {
        if (filterController.clearApplied()) startFirstPage(resetContent = true)
    }

    fun resetQuery() {
        val clearedFilter = filterController.clearApplied()
        val defaultSort = DiscoverySortDraft.fromTokens(
            tokens = emptyList(),
            defaultToken = DiscoverySortDraft.ADDED_DESC
        )
        val resetSort = mutableState.value.query.sort.tokens != defaultSort.tokens
        if (resetSort) {
            mutableState.update { state ->
                state.copy(query = state.query.copy(sort = defaultSort))
            }
        }
        if (clearedFilter || resetSort) startFirstPage(resetContent = true)
    }

    fun retryFilterLookups() = filterController.retryLookups()

    fun removeFilterChip(nodeId: String) {
        if (filterController.removeChip(nodeId)) startFirstPage(resetContent = true)
    }

    fun addFilterClause(groupId: String) = filterController.addClause(groupId)

    fun addFilterGroup(groupId: String) = filterController.addGroup(groupId)

    fun setFilterConjunction(groupId: String, conjunction: SmartPlaylistConjunction) =
        filterController.setConjunction(groupId, conjunction)

    fun removeFilterNode(nodeId: String) = filterController.removeNode(nodeId)

    fun updateFilterField(nodeId: String, field: SmartPlaylistRuleField) =
        filterController.updateField(nodeId, field)

    fun updateFilterOperator(nodeId: String, operator: SmartPlaylistFilterOperator) =
        filterController.updateOperator(nodeId, operator)

    fun onFilterTextChange(nodeId: String, text: String) =
        filterController.onTextChange(nodeId, text)

    fun onFilterNumberChange(nodeId: String, text: String) =
        filterController.onNumberChange(nodeId, text)

    fun onFilterBoolChange(nodeId: String, value: Boolean) =
        filterController.onBoolChange(nodeId, value)

    fun toggleFilterListValue(nodeId: String, value: String) =
        filterController.toggleListValue(nodeId, value)

    fun updateFilterProvider(nodeId: String, provider: String) =
        filterController.updateProvider(nodeId, provider)

    fun updateFilterMetric(nodeId: String, metric: String) =
        filterController.updateMetric(nodeId, metric)

    fun onFilterThresholdChange(nodeId: String, text: String) =
        filterController.onProviderThresholdChange(nodeId, text)

    fun onPersonQueryChange(query: String) = filterController.onPersonQueryChange(query)

    fun applySort(draft: DiscoverySortDraft) {
        val updated = DiscoverySortDraft.fromTokens(
            tokens = draft.tokens,
            defaultToken = DiscoverySortDraft.ADDED_DESC
        )
        if (updated.tokens == mutableState.value.query.sort.tokens) return
        mutableState.update { state ->
            state.copy(query = state.query.copy(sort = updated))
        }
        startFirstPage(resetContent = true)
    }

    fun setLayout(layout: DiscoveryLayout) {
        if (mutableState.value.query.layout == layout) return
        mutableState.update { state ->
            state.copy(query = state.query.copy(layout = layout))
        }
    }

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
                val current = mutableState.value.state as? FavoritesState.Loaded ?: return@launch
                val newEntries = page.items.map(contentMapper::mediaItemEntry)
                val pageResult = favoritesPageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.state as? FavoritesState.Loaded ?: return@update state
                    state.copy(
                        state = latest.copy(
                            entries = latest.entries.appendDistinctBreadth(newEntries),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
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
                val pageResult = favoritesPageState(page, requestedOffset = 0)
                val entries = page.items.map(contentMapper::mediaItemEntry)
                    .firstDistinctBreadth()
                mutableState.update {
                    it.copy(
                        state = FavoritesState.Loaded(
                            entries = entries,
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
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

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isCurrent(operation: Long, account: AccountIdentity?): Boolean =
        operation == generation && currentAccount() == account

    private fun resetForSessionChange() {
        generation += 1
        pagingGeneration += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        unauthorizedHandled = false
        filterController.reset()
        mutableState.value = FavoritesUiState()
    }

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    private companion object {
        const val SCOPE_KIND = "favorites"
        const val PAGE_SIZE = 20L
    }
}
