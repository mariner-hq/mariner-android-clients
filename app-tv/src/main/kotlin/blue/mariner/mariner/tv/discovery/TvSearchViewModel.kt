package blue.mariner.mariner.tv.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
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

/** Result phase of a TV search submission carrying the submitted query. */
sealed interface TvSearchResultState {
    data object Idle : TvSearchResultState

    data class Loading(val query: String) : TvSearchResultState

    data class Success(
        val query: String = "",
        val items: List<TvEntryUi> = emptyList(),
        val people: List<TvPersonUi> = emptyList(),
        val suggestion: String? = null,
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : TvSearchResultState

    data class Error(val query: String = "", val message: String) : TvSearchResultState
}

/** Immutable TV search screen state. */
data class TvSearchUiState(
    val query: String = "",
    val result: TvSearchResultState = TvSearchResultState.Idle
)

/** Owns TV search input, paged results and query/session fencing. */
@HiltViewModel
class TvSearchViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    private val errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvSearchUiState())
    val uiState: StateFlow<TvSearchUiState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private var generation: Long = 0L
    private var searchJob: Job? = null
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

    fun onQueryChange(value: String) {
        val current = mutableState.value
        if (value.trim() != current.result.submittedQuery()) {
            generation += 1
            searchJob?.cancel()
            loadMoreJob?.cancel()
            searchJob = null
            loadMoreJob = null
            mutableState.value = current.copy(query = value, result = TvSearchResultState.Idle)
        } else {
            mutableState.value = current.copy(query = value)
        }
    }

    fun submit() {
        submitQuery(mutableState.value.query.trim())
    }

    fun retry() {
        val query = when (val result = mutableState.value.result) {
            is TvSearchResultState.Error -> result.query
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
        val result = mutableState.value.result as? TvSearchResultState.Success ?: return
        if (!result.hasMore || result.isLoadingMore || result.query.isBlank()) return
        val operation = generation
        val requestedOffset = result.nextOffset
        loadMoreJob?.cancel()
        mutableState.update { current ->
            val success = current.result as? TvSearchResultState.Success ?: return@update current
            current.copy(result = success.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val response = gateway.search(
                    query = result.query,
                    type = null,
                    offset = requestedOffset,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current = mutableState.value.result as? TvSearchResultState.Success
                    ?: return@launch
                if (current.query != result.query) return@launch
                val pageState = responseState(response, requestedOffset)
                val newItems = response.items.mapNotNull(mapper::libraryEntry)
                val newPeople = response.people.mapNotNull(mapper::person)
                mutableState.update { state ->
                    val latest = state.result as? TvSearchResultState.Success ?: return@update state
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
                        if (state.result is TvSearchResultState.Success) {
                            state.copy(result = TvSearchResultState.Idle)
                        } else {
                            state
                        }
                    }
                } else {
                    mutableState.update { state ->
                        val latest = state.result as? TvSearchResultState.Success
                            ?: return@update state
                        if (latest.query != result.query) return@update state
                        state.copy(
                            result = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(R.string.tvSearch_loadMoreFailed)
                            )
                        )
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != generation) return@launch
                mutableState.update { state ->
                    val latest = state.result as? TvSearchResultState.Success
                        ?: return@update state
                    if (latest.query != result.query) return@update state
                    state.copy(
                        result = latest.copy(
                            isLoadingMore = false,
                            loadMoreError = context.getString(R.string.tvSearch_loadMoreFailed)
                        )
                    )
                }
            }
        }
    }

    private fun submitQuery(query: String) {
        val operation = ++generation
        searchJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        if (query.isEmpty()) {
            mutableState.update { it.copy(result = TvSearchResultState.Idle) }
            return
        }
        mutableState.update { it.copy(result = TvSearchResultState.Loading(query)) }
        searchJob = viewModelScope.launch {
            try {
                val response = gateway.search(
                    query = query,
                    type = null,
                    offset = 0,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val pageState = responseState(response, requestedOffset = 0)
                val items = response.items.mapNotNull(mapper::libraryEntry)
                    .appendDistinctEntries(emptyList())
                val people = appendDistinctPeople(
                    emptyList(),
                    response.people.mapNotNull(mapper::person)
                )
                mutableState.update { state ->
                    if (state.result !is TvSearchResultState.Loading) return@update state
                    state.copy(
                        result = TvSearchResultState.Success(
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
                    mutableState.update { it.copy(result = TvSearchResultState.Idle) }
                } else {
                    mutableState.update { state ->
                        if (state.result !is TvSearchResultState.Loading) return@update state
                        state.copy(
                            result = TvSearchResultState.Error(
                                query = query,
                                message = errorMessages.sessionMessage(error)
                            )
                        )
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != generation) return@launch
                mutableState.update { state ->
                    if (state.result !is TvSearchResultState.Loading) return@update state
                    state.copy(
                        result = TvSearchResultState.Error(
                            query = query,
                            message = errorMessages.unexpectedMessage()
                        )
                    )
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
        existing: List<TvPersonUi>,
        incoming: List<TvPersonUi>
    ): List<TvPersonUi> {
        val seen = HashSet<String>()
        val result = ArrayList<TvPersonUi>(existing.size + incoming.size)
        for (person in existing + incoming) {
            if (seen.add(person.id)) result += person
        }
        return result
    }

    private fun TvSearchResultState.submittedQuery(): String? = when (this) {
        TvSearchResultState.Idle -> null
        is TvSearchResultState.Loading -> query
        is TvSearchResultState.Success -> query
        is TvSearchResultState.Error -> query
    }

    private fun resetForSessionChange() {
        generation += 1
        searchJob?.cancel()
        loadMoreJob?.cancel()
        searchJob = null
        loadMoreJob = null
        mutableState.value = TvSearchUiState()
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
