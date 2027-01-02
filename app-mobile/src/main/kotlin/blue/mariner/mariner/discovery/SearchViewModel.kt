package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.searchPage
import blue.mariner.mariner.core.api.trimmedSuggestion
import blue.mariner.mariner.core.design.DistinctPages
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal const val SEARCH_DEBOUNCE_MILLIS: Long = 300L

/** Owns debounced search input, scope, paged submission and fenced result state. */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = mutableState.asStateFlow()

    private var resultSequence: Long = 0L
    private val window = ListingWindow(SearchResultState.Success::hasMore)
    private var pendingQuery: String? = null
    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        pendingQuery = null
        mutableState.value = SearchUiState()
    }

    fun onQueryChange(value: String) {
        val current = mutableState.value
        val normalized = value.trim()
        if (normalized == current.result.submittedQuery()) {
            mutableState.value = current.copy(query = value)
            return
        }
        if (normalized == pendingQuery) {
            mutableState.value = current.copy(query = value)
            return
        }
        invalidateWork()
        mutableState.value = current.copy(query = value, result = SearchResultState.Idle)
        if (normalized.isNotEmpty()) search(normalized, current.scope, debounce = true)
    }

    fun onScopeChange(scope: SearchScope) {
        val current = mutableState.value
        if (scope == current.scope) return
        val query = current.query.trim()
        invalidateWork()
        mutableState.value = current.copy(scope = scope, result = SearchResultState.Idle)
        if (query.isNotEmpty()) {
            startImmediateSearch(query, scope)
        }
    }

    fun clearQuery() {
        invalidateWork()
        mutableState.update { state ->
            state.copy(query = "", result = SearchResultState.Idle)
        }
    }

    fun submit() {
        val current = mutableState.value
        val query = current.query.trim()
        if (query.isEmpty()) {
            invalidateWork()
            mutableState.update { it.copy(result = SearchResultState.Idle) }
            return
        }
        startImmediateSearch(query, current.scope)
    }

    fun retry() {
        val current = mutableState.value
        val retained = current.result as? SearchResultState.Success
        if (retained?.refreshError != null) return refresh(retained)
        val query = when (val result = current.result) {
            is SearchResultState.Error -> result.query
            else -> current.query.trim()
        }
        if (query.isEmpty()) return
        startImmediateSearch(query, current.scope)
    }

    fun onSuggestionClick(suggestion: String) {
        val query = suggestion.trim()
        if (query.isEmpty()) return
        val inFlight = mutableState.value.result as? SearchResultState.Loading
        if (inFlight?.query == query) return
        invalidateWork()
        mutableState.update { it.copy(query = query, result = SearchResultState.Idle) }
        startImmediateSearch(query, mutableState.value.scope)
    }

    fun loadMore() {
        val current = mutableState.value
        val result = current.result as? SearchResultState.Success ?: return
        val scope = current.scope
        if (scope == SearchScope.People ||
            !result.hasMore ||
            result.isLoadingMore ||
            result.isRefreshing ||
            result.refreshError != null ||
            result.query.isBlank()
        ) {
            return
        }
        requests.launch { isCurrent ->
            if (mutableState.value.result !== result) return@launch
            mutableState.value = current.copy(
                result = result.copy(isLoadingMore = true, loadMoreError = null)
            )
            if (!isCurrent()) return@launch
            try {
                val page = window.read(requests, result, refreshing = false) { prefix ->
                    fetchPage(result.query, scope, prefix, result.resultId)
                }
                mutableState.update { state ->
                    if (!isCurrent()) return@update state
                    if (state.scope != scope) return@update state
                    val currentResult =
                        state.result as? SearchResultState.Success ?: return@update state
                    if (currentResult.query != result.query) return@update state
                    state.copy(result = page)
                }
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    expire(isCurrent)
                } else {
                    mutableState.update { state ->
                        if (!isCurrent()) return@update state
                        if (state.scope != scope) return@update state
                        val latest = state.result as? SearchResultState.Success
                            ?: return@update state
                        if (latest.query != result.query) return@update state
                        state.copy(
                            result = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(R.string.search_loadMoreFailed)
                            )
                        )
                    }
                }
            }
        }
    }

    internal fun resume() {
        val result = mutableState.value.result as? SearchResultState.Success ?: return
        if (window.stale && result.refreshError == null && result.loadMoreError == null) {
            refresh(result)
        }
    }

    private fun refresh(result: SearchResultState.Success) {
        if (result.isRefreshing || result.isLoadingMore) return
        val scope = mutableState.value.scope
        requests.launch { isCurrent ->
            if (mutableState.value.result !== result) return@launch
            mutableState.update {
                it.copy(result = result.copy(isRefreshing = true, refreshError = null))
            }
            if (!isCurrent()) return@launch
            try {
                val fresh = window.read(requests, null, refreshing = true) { prefix ->
                    fetchPage(result.query, scope, prefix, result.resultId)
                }
                if (isCurrent()) mutableState.update { it.copy(result = fresh) }
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    expire(isCurrent)
                } else {
                    val message = errorMessages.discoveryMessage(error)
                    mutableState.update { it.copy(result = result.copy(refreshError = message)) }
                }
            }
        }
    }

    private suspend fun fetchPage(
        query: String,
        scope: SearchScope,
        previous: SearchResultState.Success?,
        resultId: Long
    ): SearchResultState.Success {
        val offset = previous?.nextOffset ?: 0
        val response = discoveryGateway.search(query, scope.serverType, offset, PAGE_SIZE)
        requests.ensureCurrent()
        val progress = response.searchPage(offset)
        progress.requireOffset(offset.toLong())
        val items = response.items
            .filter { isVisibleEntry(it, scope) }
            .mapNotNull(contentMapper::libraryEntry)
        val people = response.people.map(contentMapper::person)
        return SearchResultState.Success(
            query = query,
            items = previous?.items.orEmpty().appendDistinctEntries(items),
            people = peoplePages.append(previous?.people.orEmpty(), people),
            suggestion = previous?.suggestion ?: response.trimmedSuggestion,
            total = response.total,
            nextOffset = progress.nextOffsetInt,
            hasMore = scope != SearchScope.People && progress.hasMore,
            resultId = resultId
        )
    }

    private fun startImmediateSearch(query: String, scope: SearchScope) {
        val current = mutableState.value
        val inFlight = current.result as? SearchResultState.Loading
        if (inFlight?.query == query && current.scope == scope) {
            // An explicit submit can finish editing while the typed search is running.
            if (inFlight.fromDebounce) {
                mutableState.value = current.copy(result = inFlight.copy(fromDebounce = false))
            }
            return
        }
        invalidateWork()
        search(query, scope, debounce = false)
    }

    private fun search(query: String, scope: SearchScope, debounce: Boolean) {
        if (debounce) pendingQuery = query
        requests.launch { isCurrent ->
            if (debounce) delay(SEARCH_DEBOUNCE_MILLIS)
            if (!isCurrent()) return@launch
            val current = mutableState.value
            if (current.query.trim() != query || current.scope != scope) return@launch
            pendingQuery = null
            mutableState.value = current.copy(
                result = SearchResultState.Loading(query, fromDebounce = debounce)
            )
            if (!isCurrent()) return@launch
            try {
                val page = window.read(requests, null, refreshing = false) {
                    fetchPage(query, scope, null, nextResultId())
                }
                mutableState.update { state ->
                    if (!isCurrent()) return@update state
                    if (state.scope != scope || state.query.trim() != query) return@update state
                    if (state.result !is SearchResultState.Loading) return@update state
                    state.copy(result = page)
                }
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    expire(isCurrent)
                } else {
                    mutableState.update { state ->
                        if (!isCurrent()) return@update state
                        if (state.scope != scope || state.query.trim() != query) {
                            return@update state
                        }
                        if (state.result !is SearchResultState.Loading) return@update state
                        state.copy(
                            result = SearchResultState.Error(
                                query = query,
                                message = errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun nextResultId(): Long {
        resultSequence += 1
        return resultSequence
    }

    private fun invalidateWork() {
        requests.cancelAll()
        pendingQuery = null
    }

    private fun isVisibleEntry(entry: LibraryEntry, scope: SearchScope): Boolean {
        val kind = entry.kind.trim().lowercase()
        if (kind == "music" || kind == "audio") return false
        return when (scope) {
            SearchScope.All, SearchScope.People -> true
            SearchScope.Movies -> kind == "movie"
            SearchScope.Tv -> kind == "tv" || kind == "show" || kind == "series"
        }
    }

    private val peoplePages = DistinctPages(PersonUi::id)

    private fun SearchResultState.submittedQuery(): String? = when (this) {
        SearchResultState.Idle -> null
        is SearchResultState.Loading -> query
        is SearchResultState.Success -> query
        is SearchResultState.Error -> query
    }

    private fun expire(isCurrent: () -> Boolean) {
        requests.unauthorized()
        if (isCurrent()) mutableState.update { it.copy(result = SearchResultState.Idle) }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
