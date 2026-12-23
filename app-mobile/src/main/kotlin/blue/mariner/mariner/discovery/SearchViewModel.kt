package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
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

/** Owns search input, paged submission and fenced result state. */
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
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null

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
        if (value.trim() != current.result.submittedQuery()) {
            generation += 1
            searchJob?.cancel()
            loadMoreJob?.cancel()
            searchJob = null
            loadMoreJob = null
            mutableState.value = current.copy(query = value, result = SearchResultState.Idle)
        } else {
            mutableState.value = current.copy(query = value)
        }
    }

    fun submit() {
        submitQuery(mutableState.value.query.trim())
    }

    fun retry() {
        val query = when (val result = mutableState.value.result) {
            is SearchResultState.Error -> result.query
            else -> mutableState.value.query.trim()
        }
        submitQuery(query)
    }

    fun onSuggestionClick(suggestion: String) {
        val query = suggestion.trim()
        if (query.isEmpty()) return
        mutableState.update { it.copy(query = query) }
        submitQuery(query)
    }

    fun loadMore() {
        val result = mutableState.value.result as? SearchResultState.Success ?: return
        if (!result.hasMore || result.isLoadingMore || result.query.isBlank()) return
        val operation = generation
        val requestedOffset = result.nextOffset
        loadMoreJob?.cancel()
        mutableState.update { current ->
            val success = current.result as? SearchResultState.Success ?: return@update current
            current.copy(result = success.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val response = discoveryGateway.search(
                    query = result.query,
                    type = null,
                    offset = requestedOffset,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current =
                    mutableState.value.result as? SearchResultState.Success ?: return@launch
                if (current.query != result.query) return@launch
                val pageState = responseState(response, requestedOffset)
                val newItems = response.items.mapNotNull(contentMapper::libraryEntry)
                val newPeople = response.people.map(contentMapper::person)
                mutableState.update { state ->
                    val latest = state.result as? SearchResultState.Success ?: return@update state
                    if (latest.query != result.query) return@update state
                    state.copy(
                        result = latest.copy(
                            items = latest.items.appendDistinctEntries(newItems),
                            people = appendDistinctPeople(latest.people, newPeople),
                            suggestion = latest.suggestion ?: pageState.suggestion,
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
                        if (state.result is SearchResultState.Success) {
                            state.copy(result = SearchResultState.Idle)
                        } else {
                            state
                        }
                    }
                } else {
                    mutableState.update { state ->
                        val latest =
                            state.result as? SearchResultState.Success ?: return@update state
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

    private fun submitQuery(query: String) {
        val inFlight = mutableState.value.result as? SearchResultState.Loading
        if (query.isNotEmpty() && inFlight?.query == query) {
            return
        }
        val operation = ++generation
        searchJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        if (query.isEmpty()) {
            mutableState.update { it.copy(result = SearchResultState.Idle) }
            return
        }
        mutableState.update { it.copy(result = SearchResultState.Loading(query)) }
        searchJob = viewModelScope.launch {
            try {
                val response = discoveryGateway.search(
                    query = query,
                    type = null,
                    offset = 0,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val pageState = responseState(response, requestedOffset = 0)
                val items = response.items.mapNotNull(contentMapper::libraryEntry)
                    .firstDistinctEntries()
                val people =
                    appendDistinctPeople(emptyList(), response.people.map(contentMapper::person))
                mutableState.update { state ->
                    if (state.result !is SearchResultState.Loading) return@update state
                    state.copy(
                        result = SearchResultState.Success(
                            query = query,
                            items = items,
                            people = people,
                            suggestion = pageState.suggestion,
                            total = response.total,
                            nextOffset = pageState.nextOffset,
                            hasMore = pageState.hasMore
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.update { it.copy(result = SearchResultState.Idle) }
                } else {
                    mutableState.update { state ->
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

    private fun responseState(response: SearchResponse, requestedOffset: Int): SearchPageState {
        val returnedOffset = if (response.offset != 0L || requestedOffset == 0) {
            response.offset
        } else {
            requestedOffset.toLong()
        }
        val span = if (response.limit > 0) response.limit else response.items.size.toLong()
        val nextOffsetLong = returnedOffset + span
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = nextOffsetLong < response.total &&
            (response.items.isNotEmpty() || response.people.isNotEmpty())
        return SearchPageState(
            nextOffset = nextOffset,
            hasMore = hasMore,
            suggestion = response.suggestion?.trim()?.takeIf(String::isNotEmpty)
        )
    }

    private fun appendDistinctPeople(
        existing: List<PersonUi>,
        incoming: List<PersonUi>
    ): List<PersonUi> {
        val seen = HashSet<String>()
        val result = ArrayList<PersonUi>(existing.size + incoming.size)
        for (person in existing + incoming) {
            if (seen.add(person.id)) result += person
        }
        return result
    }

    private fun SearchResultState.submittedQuery(): String? = when (this) {
        SearchResultState.Idle -> null
        is SearchResultState.Loading -> query
        is SearchResultState.Success -> query
        is SearchResultState.Error -> query
    }

    private fun resetForSessionChange() {
        generation += 1
        searchJob?.cancel()
        loadMoreJob?.cancel()
        searchJob = null
        loadMoreJob = null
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
