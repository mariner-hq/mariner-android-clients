package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.design.DistinctPages
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val SEARCH_DEBOUNCE_MILLIS: Long = 300L

/** Owns debounced search input, scope, paged submission and fenced result state. */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var resultSequence: Long = 0L
    private var debounceJob: Job? = null
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null
    private var pendingQuery: String? = null
    private var pendingScope: SearchScope? = null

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
    }

    fun onQueryChange(value: String) {
        val current = mutableState.value
        val normalized = value.trim()
        if (normalized == current.result.submittedQuery()) {
            mutableState.value = current.copy(query = value)
            return
        }
        if (normalized.isNotEmpty() &&
            normalized == pendingQuery &&
            current.scope == pendingScope
        ) {
            mutableState.value = current.copy(query = value)
            return
        }
        invalidateWork()
        if (normalized.isEmpty()) {
            mutableState.value = current.copy(query = value, result = SearchResultState.Idle)
            return
        }
        mutableState.value = current.copy(query = value, result = SearchResultState.Idle)
        scheduleDebouncedSearch(normalized, current.scope)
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
            result.query.isBlank()
        ) {
            return
        }
        val operation = generation
        val requestedOffset = result.nextOffset
        loadMoreJob?.cancel()
        mutableState.update { state ->
            val latest = state.result as? SearchResultState.Success ?: return@update state
            if (latest.query != result.query) return@update state
            state.copy(result = latest.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val response = discoveryGateway.search(
                    query = result.query,
                    type = scope.serverType,
                    offset = requestedOffset,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val latestState = mutableState.value
                if (latestState.scope != scope) return@launch
                val latest = latestState.result as? SearchResultState.Success ?: return@launch
                if (latest.query != result.query) return@launch
                val pageState = responseState(response, requestedOffset, scope)
                val newItems = response.items
                    .filter { isVisibleEntry(it, scope) }
                    .mapNotNull(contentMapper::libraryEntry)
                val newPeople = response.people.map(contentMapper::person)
                mutableState.update { state ->
                    if (operation != generation) return@update state
                    if (state.scope != scope) return@update state
                    val currentResult =
                        state.result as? SearchResultState.Success ?: return@update state
                    if (currentResult.query != result.query) return@update state
                    state.copy(
                        result = currentResult.copy(
                            items = currentResult.items.appendDistinctEntries(newItems),
                            people = peoplePages.append(currentResult.people, newPeople),
                            suggestion = currentResult.suggestion ?: pageState.suggestion,
                            total = response.total,
                            nextOffset = pageState.nextOffset,
                            hasMore = pageState.hasMore,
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
                    handleUnauthorized()
                    mutableState.update { state ->
                        if (state.result is SearchResultState.Success && state.scope == scope) {
                            state.copy(result = SearchResultState.Idle)
                        } else {
                            state
                        }
                    }
                } else {
                    mutableState.update { state ->
                        if (operation != generation) return@update state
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

    private fun scheduleDebouncedSearch(query: String, scope: SearchScope) {
        val operation = generation
        pendingQuery = query
        pendingScope = scope
        debounceJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MILLIS)
            if (operation != generation) return@launch
            debounceJob = null
            pendingQuery = null
            pendingScope = null
            val current = mutableState.value
            if (current.query.trim() != query || current.scope != scope) return@launch
            val inFlight = current.result as? SearchResultState.Loading
            if (inFlight?.query == query) return@launch
            mutableState.update { state ->
                if (state.query.trim() != query || state.scope != scope) {
                    state
                } else {
                    state.copy(result = SearchResultState.Loading(query))
                }
            }
            if (operation != generation) return@launch
            launchSearch(query, scope, operation)
        }
    }

    private fun startImmediateSearch(query: String, scope: SearchScope) {
        val current = mutableState.value
        val inFlight = current.result as? SearchResultState.Loading
        if (inFlight?.query == query && current.scope == scope) return
        invalidateWork()
        val operation = generation
        mutableState.update { state ->
            if (state.query.trim() != query || state.scope != scope) {
                state
            } else {
                state.copy(result = SearchResultState.Loading(query))
            }
        }
        launchSearch(query, scope, operation)
    }

    private fun launchSearch(query: String, scope: SearchScope, operation: Long) {
        searchJob = viewModelScope.launch {
            try {
                val response = discoveryGateway.search(
                    query = query,
                    type = scope.serverType,
                    offset = 0,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val pageState = responseState(response, requestedOffset = 0, scope = scope)
                val items = response.items
                    .filter { isVisibleEntry(it, scope) }
                    .mapNotNull(contentMapper::libraryEntry)
                    .firstDistinctEntries()
                val people =
                    peoplePages.append(emptyList(), response.people.map(contentMapper::person))
                val resultId = nextResultId()
                mutableState.update { state ->
                    if (operation != generation) return@update state
                    if (state.scope != scope || state.query.trim() != query) return@update state
                    if (state.result !is SearchResultState.Loading) return@update state
                    state.copy(
                        result = SearchResultState.Success(
                            query = query,
                            items = items,
                            people = people,
                            suggestion = pageState.suggestion,
                            total = response.total,
                            nextOffset = pageState.nextOffset,
                            hasMore = pageState.hasMore,
                            isLoadingMore = false,
                            loadMoreError = null,
                            resultId = resultId
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.update { state ->
                        if (state.scope == scope && state.query.trim() == query) {
                            state.copy(result = SearchResultState.Idle)
                        } else {
                            state
                        }
                    }
                } else {
                    mutableState.update { state ->
                        if (operation != generation) return@update state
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
        debounceJob?.cancel()
        debounceJob = null
        searchJob?.cancel()
        searchJob = null
        loadMoreJob?.cancel()
        loadMoreJob = null
        pendingQuery = null
        pendingScope = null
        generation += 1
    }

    private fun responseState(
        response: SearchResponse,
        requestedOffset: Int,
        scope: SearchScope
    ): SearchPageState {
        val returnedOffset = if (response.offset != 0L || requestedOffset == 0) {
            response.offset
        } else {
            requestedOffset.toLong()
        }
        val span = if (response.limit > 0) response.limit else response.items.size.toLong()
        val nextOffsetLong = returnedOffset + span
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = scope != SearchScope.People &&
            nextOffsetLong < response.total &&
            (response.items.isNotEmpty() || response.people.isNotEmpty())
        return SearchPageState(
            nextOffset = nextOffset,
            hasMore = hasMore,
            suggestion = response.suggestion?.trim()?.takeIf(String::isNotEmpty)
        )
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

    private fun resetForSessionChange() {
        invalidateWork()
        mutableState.value = SearchUiState()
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

    private data class SearchPageState(
        val nextOffset: Int,
        val hasMore: Boolean,
        val suggestion: String?
    )

    private companion object {
        const val PAGE_SIZE = 20
    }
}
