package blue.mariner.mariner.tv.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.searchPage
import blue.mariner.mariner.core.api.trimmedSuggestion
import blue.mariner.mariner.core.design.DistinctPages
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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
    val result: TvSearchResultState = TvSearchResultState.Idle,
    val queryFromEditor: Boolean = false
)

/** Owns TV search input, paged results and query/session fencing. */
@HiltViewModel
class TvSearchViewModel @Inject constructor(
    private val gateway: TvGateway,
    sessionGateway: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvSearchUiState())
    val uiState: StateFlow<TvSearchUiState> = mutableState.asStateFlow()

    private val peoplePages = DistinctPages(TvPersonUi::id)
    private val request = TvDiscoveryRequests(viewModelScope, sessionGateway, errorMessages) {
        mutableState.value = TvSearchUiState()
    }.slot()

    fun onQueryChange(value: String) {
        val edited = mutableState.value.copy(query = value, queryFromEditor = true)
        mutableState.value = if (value.trim() != edited.result.submittedQuery()) {
            request.cancel()
            edited.copy(result = TvSearchResultState.Idle)
        } else {
            edited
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
        mutableState.update { it.copy(query = query, queryFromEditor = false) }
        submitQuery(query)
    }

    fun loadMore() {
        val result = mutableState.value.result as? TvSearchResultState.Success ?: return
        if (!result.hasMore || result.isLoadingMore || result.query.isBlank()) return
        search(result.query, result)
    }

    private fun submitQuery(query: String) {
        if (query.isEmpty()) {
            request.cancel()
            publish(TvSearchResultState.Idle)
        } else {
            search(query, previous = null)
        }
    }

    private fun search(query: String, previous: TvSearchResultState.Success?) {
        val offset = previous?.nextOffset ?: 0
        publish(
            previous?.copy(isLoadingMore = true, loadMoreError = null)
                ?: TvSearchResultState.Loading(query)
        )
        request.replace(
            fetch = {
                val response = gateway.search(
                    query,
                    type = null,
                    offset = offset,
                    limit = PAGE_SIZE
                )
                val window = response.searchPage(offset)
                val items = response.items.mapNotNull(mapper::libraryEntry)
                val people = response.people.mapNotNull(mapper::person)
                TvSearchResultState.Success(
                    query = query,
                    items = previous?.items.orEmpty().appendDistinctEntries(items),
                    people = peoplePages.append(previous?.people.orEmpty(), people),
                    suggestion = previous?.suggestion ?: response.trimmedSuggestion,
                    total = response.total,
                    nextOffset = window.nextOffsetInt,
                    hasMore = window.hasMore && window.nextOffsetInt > offset
                )
            },
            failure = { message ->
                publish(
                    previous?.copy(
                        isLoadingMore = false,
                        loadMoreError = context.getString(R.string.tvSearch_loadMoreFailed)
                    ) ?: TvSearchResultState.Error(query, message)
                )
            },
            success = ::publish
        )
    }

    private fun publish(result: TvSearchResultState) {
        mutableState.update { it.copy(result = result) }
    }

    private fun TvSearchResultState.submittedQuery(): String? = when (this) {
        TvSearchResultState.Idle -> null
        is TvSearchResultState.Loading -> query
        is TvSearchResultState.Success -> query
        is TvSearchResultState.Error -> query
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
