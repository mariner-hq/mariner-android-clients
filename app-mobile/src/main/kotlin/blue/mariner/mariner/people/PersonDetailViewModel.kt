package blue.mariner.mariner.people

import android.content.Context
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryGateway
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryListingViewModel
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.DiscoverySortDraft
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

/** Loads a person record and filtered, sorted credits independently with route-name resilience. */
@HiltViewModel
class PersonDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    discoveryGateway: DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    smartPlaylistMapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        blue.mariner.mariner.discovery.DiscoveryContentMapper(context),
        GenreLabels(context)
    )
) : DiscoveryListingViewModel<PersonDetailUiState>(
    initial = PersonDetailUiState(),
    queryOf = { it.query },
    withQuery = { state, query -> state.copy(query = query) },
    sessionGateway = sessionGateway,
    breadthGateway = breadthGateway,
    discoveryGateway = discoveryGateway,
    mapper = smartPlaylistMapper,
    context = context
) {
    private var personGeneration: Long = 0L
    private var creditsGeneration: Long = 0L
    private var currentId: String? = null
    private var personJob: Job? = null
    private var creditsJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        observeListing(::resetForSessionChange)
    }

    override fun reloadQuery() = restartCredits()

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
                val pageResult = page.browsePage(requestedOffset.toLong())
                mutableState.update { state ->
                    val latest = state.credits as? PersonCreditsState.Loaded
                        ?: return@update state
                    state.copy(
                        credits = latest.copy(
                            entries = current.entries.appendDistinctEntries(
                                page.items.mapNotNull(mapper::libraryEntry)
                            ),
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
                val pageResult = page.browsePage(requestedOffset = 0)
                mutableState.update { state ->
                    state.copy(
                        credits = PersonCreditsState.Loaded(
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffsetInt,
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

    private fun isInvalidQuery(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode == 422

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
        mutableState.value = PersonDetailUiState()
    }

    private companion object {
        const val SCOPE_KIND = "person"
        const val PAGE_SIZE = 20L
    }
}
