package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.session.SessionStorageException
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

/** Loads one library page by page with filter/sort and stale response fencing. */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    private val breadthGateway: DiscoveryBreadthGateway = DiscoveryBreadthGateway.Unavailable,
    private val mapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        contentMapper,
        GenreLabels(context)
    )
) : ViewModel() {
    private val mutableState = MutableStateFlow(BrowseUiState())
    val uiState: StateFlow<BrowseUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentRequest: LibraryRequest? = null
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

    fun load(libraryId: String, libraryName: String, libraryType: String) {
        val request = LibraryRequest(libraryId, libraryName, libraryType)
        if (request == currentRequest && mutableState.value.state !is BrowseState.Error) return
        currentRequest = request
        startFirstPage(resetContent = true)
    }

    fun retry() {
        if (currentRequest == null) return
        startFirstPage(resetContent = true)
    }

    fun refresh() {
        if (currentRequest == null) return
        startFirstPage(resetContent = false)
    }

    fun openFilters() = filterController.openSheet()

    fun closeFilters() = filterController.closeSheet()

    fun clearFilterSheet() = filterController.clearSheet()

    fun applyFilter() {
        if (filterController.applySheet() && currentRequest != null) {
            startFirstPage(resetContent = true)
        }
    }

    fun clearFilters() {
        if (filterController.clearApplied() && currentRequest != null) {
            startFirstPage(resetContent = true)
        }
    }

    fun resetQuery() {
        val clearedFilter = filterController.clearApplied()
        val defaultSort = DiscoverySortDraft.fromTokens(
            tokens = emptyList(),
            defaultToken = DiscoverySortDraft.TITLE_ASC
        )
        val resetSort = mutableState.value.query.sort.tokens != defaultSort.tokens
        if (resetSort) {
            mutableState.update { state ->
                state.copy(query = state.query.copy(sort = defaultSort))
            }
        }
        if ((clearedFilter || resetSort) && currentRequest != null) {
            startFirstPage(resetContent = true)
        }
    }

    fun retryFilterLookups() = filterController.retryLookups()

    fun removeFilterChip(nodeId: String) {
        if (filterController.removeChip(nodeId) && currentRequest != null) {
            startFirstPage(resetContent = true)
        }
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
            defaultToken = DiscoverySortDraft.TITLE_ASC
        )
        if (updated.tokens == mutableState.value.query.sort.tokens) return
        mutableState.update { state ->
            state.copy(query = state.query.copy(sort = updated))
        }
        if (currentRequest != null) startFirstPage(resetContent = true)
    }

    fun setLayout(layout: DiscoveryLayout) {
        if (mutableState.value.query.layout == layout) return
        mutableState.update { state ->
            state.copy(query = state.query.copy(layout = layout))
        }
    }

    fun loadMore() {
        val request = currentRequest ?: return
        val loaded = mutableState.value.state as? BrowseState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        val cursor = loaded.nextCursor
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.browse(browseRequest(request, cursor, requestedOffset))
                if (operation != generation) return@launch
                val current = mutableState.value.state as? BrowseState.Loaded ?: return@launch
                val merged = current.entries.appendDistinctEntries(
                    page.items.mapNotNull(contentMapper::libraryEntry)
                )
                val pageResult = pageState(page, requestedOffset)
                mutableState.update {
                    it.copy(
                        state = current.copy(
                            entries = merged,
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
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    resetAfterUnauthorized()
                } else {
                    val current = mutableState.value.state as? BrowseState.Loaded ?: return@launch
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.browse_loadMoreFailed)
                    }
                    mutableState.update {
                        it.copy(
                            state = current.copy(
                                isLoadingMore = false,
                                loadMoreError = message
                            )
                        )
                    }
                }
            }
        }
    }

    private fun browseRequest(
        request: LibraryRequest,
        cursor: String?,
        offset: Long
    ): BrowseRequest = BrowseRequest(
        scope = BrowseScope(kind = SCOPE_KIND, id = request.id),
        sorts = mutableState.value.query.sort.tokens,
        cursor = cursor,
        offset = if (cursor == null) offset else null,
        limit = PAGE_SIZE,
        filter = filterController.appliedFilter.compiledFilter
    )

    private fun startFirstPage(resetContent: Boolean) {
        val request = currentRequest ?: return
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val title = contentMapper.libraryTitle(request.name)
        val typeLabel = contentMapper.libraryTypeLabel(request.type)
        val query = mutableState.value.query
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? BrowseState.Loaded
        }
        if (previous != null) {
            mutableState.value = BrowseUiState(
                libraryTitle = title,
                typeLabel = typeLabel,
                libraryType = request.type,
                state = previous.copy(
                    isRefreshing = true,
                    refreshError = null,
                    isLoadingMore = false,
                    loadMoreError = null
                ),
                query = query
            )
        } else {
            mutableState.value = BrowseUiState(
                libraryTitle = title,
                typeLabel = typeLabel,
                libraryType = request.type,
                state = BrowseState.Loading,
                query = query
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.browse(
                    browseRequest(request, cursor = null, offset = 0L)
                )
                if (operation != generation) return@launch
                val pageResult = pageState(page, requestedOffset = 0L)
                mutableState.update {
                    it.copy(
                        state = BrowseState.Loaded(
                            entries = page.items.mapNotNull(contentMapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore,
                            offset = pageResult.offset,
                            nextCursor = pageResult.nextCursor
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    resetAfterUnauthorized()
                } else if (previous != null) {
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.browse_refreshFailed)
                    }
                    mutableState.update {
                        it.copy(
                            state = previous.copy(
                                isRefreshing = false,
                                refreshError = message
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            state = BrowseState.Error(errorMessages.discoveryListingMessage(error))
                        )
                    }
                }
            }
        }
    }

    private fun pageState(page: PaginatedLibraryEntries, requestedOffset: Long): PageState {
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0L) {
            page.offset
        } else {
            requestedOffset
        }
        val nextOffset = returnedOffset + page.items.size.toLong()
        val nextCursor = page.nextCursor?.trim()?.takeIf(String::isNotEmpty)
        val hasMore = page.items.isNotEmpty() &&
            (nextCursor != null || nextOffset < page.total)
        return PageState(
            offset = returnedOffset,
            nextOffset = nextOffset,
            nextCursor = nextCursor,
            hasMore = hasMore
        )
    }

    private fun isInvalidQuery(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode == 422

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        currentRequest = null
        unauthorizedHandled = false
        filterController.reset()
        mutableState.value = BrowseUiState()
    }

    private fun resetAfterUnauthorized() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        currentRequest = null
        mutableState.value = BrowseUiState(state = BrowseState.Loading)
    }

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch { handleUnauthorized() }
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

    private data class LibraryRequest(val id: String, val name: String?, val type: String)

    private data class PageState(
        val offset: Long,
        val nextOffset: Long,
        val nextCursor: String?,
        val hasMore: Boolean
    )

    private companion object {
        const val SCOPE_KIND = "library"
        const val PAGE_SIZE = 24L
    }
}
