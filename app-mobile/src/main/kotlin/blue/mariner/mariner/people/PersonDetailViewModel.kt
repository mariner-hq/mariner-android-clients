package blue.mariner.mariner.people

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryFilterController
import blue.mariner.mariner.discovery.DiscoveryGateway
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries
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

/** Loads a person record and filtered, sorted credits independently with route-name resilience. */
@HiltViewModel
class PersonDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    private val smartPlaylistMapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        blue.mariner.mariner.discovery.DiscoveryContentMapper(context),
        GenreLabels(context)
    )
) : ViewModel() {
    private val mutableState = MutableStateFlow(PersonDetailUiState())
    val uiState: StateFlow<PersonDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var personGeneration: Long = 0L
    private var creditsGeneration: Long = 0L
    private var currentId: String? = null
    private var personJob: Job? = null
    private var creditsJob: Job? = null
    private var loadMoreJob: Job? = null
    private var unauthorizedHandled = false

    private val filterController = DiscoveryFilterController(
        scope = viewModelScope,
        mapper = smartPlaylistMapper,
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

    fun load(personId: String, name: String) {
        if (personId.isBlank()) return
        if (personId == currentId &&
            mutableState.value.presentation != PersonDetailPresentation.Failed
        ) {
            return
        }
        val isNewPerson = personId != currentId
        if (isNewPerson) {
            filterController.reset()
        }
        currentId = personId
        personGeneration += 1
        creditsGeneration += 1
        personJob?.cancel()
        creditsJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val query = if (isNewPerson) {
            DiscoveryQueryUi(
                sort = DiscoverySortDraft.titleAsc(),
                layout = DiscoveryLayout.List
            )
        } else {
            mutableState.value.query
        }
        mutableState.value = PersonDetailUiState(
            personId = personId,
            routeName = name,
            person = PersonRecordState.Loading,
            credits = PersonCreditsState.Loading,
            query = query
        )
        startPerson(personId, personGeneration)
        startCredits(personId, creditsGeneration)
    }

    fun retryPerson() {
        val personId = currentId ?: return
        personGeneration += 1
        startPerson(personId, personGeneration)
    }

    fun retryCredits() {
        restartCredits()
    }

    fun openFilters() = filterController.openSheet()

    fun closeFilters() = filterController.closeSheet()

    fun clearFilterSheet() = filterController.clearSheet()

    fun applyFilter() {
        if (filterController.applySheet()) restartCredits()
    }

    fun clearFilters() {
        if (filterController.clearApplied()) restartCredits()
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
        if (clearedFilter || resetSort) restartCredits()
    }

    fun retryFilterLookups() = filterController.retryLookups()

    fun removeFilterChip(nodeId: String) {
        if (filterController.removeChip(nodeId)) restartCredits()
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
        restartCredits()
    }

    fun setLayout(layout: DiscoveryLayout) {
        if (mutableState.value.query.layout == layout) return
        mutableState.update { state ->
            state.copy(query = state.query.copy(layout = layout))
        }
    }

    fun loadMoreCredits() {
        val personId = currentId ?: return
        val loaded = mutableState.value.credits as? PersonCreditsState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore) return
        val operation = creditsGeneration
        val requestedOffset = loaded.nextOffset
        val cursor = loaded.nextCursor
        loadMoreJob?.cancel()
        mutableState.update { state ->
            val credits = state.credits as? PersonCreditsState.Loaded ?: return@update state
            state.copy(
                credits = credits.copy(isLoadingMore = true, loadMoreError = null)
            )
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.browse(
                    creditsRequest(personId, cursor = cursor, offset = requestedOffset.toLong())
                )
                if (operation != creditsGeneration) return@launch
                val current = mutableState.value.credits as? PersonCreditsState.Loaded
                    ?: return@launch
                val pageResult = pageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.credits as? PersonCreditsState.Loaded
                        ?: return@update state
                    state.copy(
                        credits = latest.copy(
                            entries = current.entries.appendDistinctEntries(
                                page.items.mapNotNull(mapper::libraryEntry)
                            ),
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
                if (operation != creditsGeneration) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                } else {
                    val latest = mutableState.value.credits as? PersonCreditsState.Loaded
                        ?: return@launch
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.people_detailCreditsLoadMoreFailed)
                    }
                    mutableState.update { state ->
                        state.copy(
                            credits = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = message
                            )
                        )
                    }
                }
            }
        }
    }

    private fun restartCredits() {
        val personId = currentId ?: return
        creditsGeneration += 1
        creditsJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        startCredits(personId, creditsGeneration)
    }

    private fun creditsRequest(personId: String, cursor: String?, offset: Long): BrowseRequest {
        val query = mutableState.value.query
        return BrowseRequest(
            scope = BrowseScope(kind = SCOPE_KIND, id = personId),
            sorts = query.sort.tokens,
            cursor = cursor,
            offset = if (cursor == null) offset else null,
            limit = PAGE_SIZE,
            filter = filterController.appliedFilter.compiledFilter
        )
    }

    private fun startPerson(personId: String, operation: Long) {
        val account = currentAccount()
        personJob?.cancel()
        mutableState.update { state ->
            state.copy(person = PersonRecordState.Loading)
        }
        personJob = viewModelScope.launch {
            try {
                val person = breadthGateway.person(personId)
                if (!isCurrentPerson(operation, personId, account)) return@launch
                mutableState.update { state ->
                    state.copy(person = PersonRecordState.Loaded(mapper.person(person)))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentPerson(operation, personId, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(person = PersonRecordState.Loading) }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            person = PersonRecordState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun startCredits(personId: String, operation: Long) {
        val account = currentAccount()
        creditsJob?.cancel()
        mutableState.update { state ->
            state.copy(credits = PersonCreditsState.Loading)
        }
        creditsJob = viewModelScope.launch {
            try {
                val page = breadthGateway.browse(
                    creditsRequest(personId, cursor = null, offset = 0L)
                )
                if (!isCurrentCredits(operation, personId, account)) return@launch
                val pageResult = pageState(page, requestedOffset = 0)
                mutableState.update { state ->
                    state.copy(
                        credits = PersonCreditsState.Loaded(
                            entries = page.items.mapNotNull(mapper::libraryEntry)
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
                if (!isCurrentCredits(operation, personId, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(credits = PersonCreditsState.Loading) }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            credits = PersonCreditsState.Error(
                                errorMessages.discoveryListingMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun pageState(page: PaginatedLibraryEntries, requestedOffset: Int): PageState {
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
            page.offset
        } else {
            requestedOffset.toLong()
        }
        val nextOffsetLong = returnedOffset + page.items.size.toLong()
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val nextCursor = page.nextCursor?.trim()?.takeIf(String::isNotEmpty)
        val hasMore = page.items.isNotEmpty() &&
            (nextCursor != null || nextOffsetLong < page.total)
        return PageState(
            offset = returnedOffset,
            nextOffset = nextOffset,
            nextCursor = nextCursor,
            hasMore = hasMore
        )
    }

    private fun isInvalidQuery(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode == 422

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isCurrentPerson(
        operation: Long,
        personId: String,
        account: AccountIdentity?
    ): Boolean = operation == personGeneration &&
        currentId == personId &&
        currentAccount() == account

    private fun isCurrentCredits(
        operation: Long,
        personId: String,
        account: AccountIdentity?
    ): Boolean = operation == creditsGeneration &&
        currentId == personId &&
        currentAccount() == account

    private fun resetForSessionChange() {
        personGeneration += 1
        creditsGeneration += 1
        personJob?.cancel()
        creditsJob?.cancel()
        loadMoreJob?.cancel()
        personJob = null
        creditsJob = null
        loadMoreJob = null
        currentId = null
        unauthorizedHandled = false
        filterController.reset()
        mutableState.value = PersonDetailUiState()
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

    private data class PageState(
        val offset: Long,
        val nextOffset: Int,
        val nextCursor: String?,
        val hasMore: Boolean
    )

    private companion object {
        const val SCOPE_KIND = "person"
        const val PAGE_SIZE = 20L
    }
}
