package blue.mariner.mariner.people

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedPeopleResponse
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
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

/** Paginated people listing with verified sort, direction and role filters. */
@HiltViewModel
class PeopleViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(PeopleUiState())
    val uiState: StateFlow<PeopleUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var unauthorizedHandled = false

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

    fun load() = startFirstPage(resetContent = true)

    fun retry() = startFirstPage(resetContent = true)

    fun refresh() = startFirstPage(resetContent = false)

    fun setSort(sort: PeopleSortOption) {
        val current = mutableState.value.controls
        if (current.sort == sort) return
        mutableState.update { state ->
            state.copy(controls = state.controls.withSort(sort))
        }
        reloadControls()
    }

    fun setDirection(direction: PeopleSortDirection) {
        val current = mutableState.value.controls
        val updated = current.withDirection(direction)
        if (updated == current) return
        mutableState.update { state -> state.copy(controls = updated) }
        reloadControls()
    }

    fun onRoleInputChange(input: String) {
        val current = mutableState.value.controls
        if (current.roleInput == input) return
        mutableState.update { state ->
            state.copy(controls = state.controls.copy(roleInput = input))
        }
    }

    fun applyRoles() {
        val current = mutableState.value.controls
        val updated = current.applyRoles()
        if (updated == current) return
        mutableState.update { state -> state.copy(controls = updated) }
        if (updated.roleParam != current.roleParam) reloadControls()
    }

    fun clearRoles() {
        val current = mutableState.value.controls
        if (current.roleInput.isBlank() && current.appliedRoles.isEmpty()) return
        val updated = current.clearRoles()
        mutableState.update { state -> state.copy(controls = updated) }
        if (updated.roleParam != current.roleParam) reloadControls()
    }

    private fun reloadControls() {
        startFirstPage(resetContent = true)
    }

    fun loadMore() {
        val loaded = mutableState.value.state as? PeopleState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        val controls = mutableState.value.controls
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.people(
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE,
                    sort = controls.sortParam,
                    direction = controls.directionParam,
                    role = controls.roleParam
                )
                if (operation != generation ||
                    controlsQueryChanged(controls)
                ) {
                    return@launch
                }
                val current = mutableState.value.state as? PeopleState.Loaded ?: return@launch
                val upcoming = page.people.map(mapper::person)
                val merged = appendDistinctPeople(current.people, upcoming)
                val pageResult = pageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.state as? PeopleState.Loaded ?: return@update state
                    state.copy(
                        state = latest.copy(
                            people = merged,
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore,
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
                    mutableState.update { state ->
                        state.copy(state = PeopleState.Loading)
                    }
                } else {
                    val latest = mutableState.value.state as? PeopleState.Loaded ?: return@launch
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.people_loadMoreFailed)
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

    private fun startFirstPage(resetContent: Boolean) {
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val controls = mutableState.value.controls
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? PeopleState.Loaded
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
            mutableState.value = PeopleUiState(
                state = PeopleState.Loading,
                controls = controls
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val page = breadthGateway.people(
                    offset = 0L,
                    limit = PAGE_SIZE,
                    sort = controls.sortParam,
                    direction = controls.directionParam,
                    role = controls.roleParam
                )
                if (operation != generation || controlsQueryChanged(controls)) return@launch
                val pageResult = pageState(page, requestedOffset = 0)
                mutableState.update { state ->
                    state.copy(
                        state = PeopleState.Loaded(
                            people = page.people.map(mapper::person),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
                        mutableState.update { state ->
                            state.copy(state = PeopleState.Loading)
                        }
                    }
                    previous != null -> {
                        val latest = mutableState.value.state as? PeopleState.Loaded ?: previous
                        val message = if (isInvalidQuery(error)) {
                            errorMessages.discoveryListingMessage(error)
                        } else {
                            context.getString(R.string.people_refreshFailed)
                        }
                        mutableState.update { state ->
                            state.copy(
                                state = latest.copy(
                                    isRefreshing = false,
                                    refreshError = message,
                                    isLoadingMore = false,
                                    loadMoreError = null
                                )
                            )
                        }
                    }
                    else -> {
                        mutableState.update { state ->
                            state.copy(
                                state = PeopleState.Error(
                                    errorMessages.discoveryListingMessage(error)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun controlsQueryChanged(captured: PeopleControlUi): Boolean {
        val current = mutableState.value.controls
        return current.sortParam != captured.sortParam ||
            current.directionParam != captured.directionParam ||
            current.roleParam != captured.roleParam
    }

    private fun isInvalidQuery(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode == 422

    private fun appendDistinctPeople(
        existing: List<PeopleItemUi>,
        incoming: List<PeopleItemUi>
    ): List<PeopleItemUi> {
        val seen = HashSet<String>()
        val result = ArrayList<PeopleItemUi>(existing.size + incoming.size)
        for (person in existing + incoming) {
            if (seen.add(person.id)) result += person
        }
        return result
    }

    private fun pageState(page: PaginatedPeopleResponse, requestedOffset: Int): PageState {
        val span = if (page.limit > 0) page.limit else page.people.size.toLong()
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
            page.offset
        } else {
            requestedOffset.toLong()
        }
        val nextOffsetLong = returnedOffset + span
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = page.people.isNotEmpty() && nextOffsetLong < page.total
        return PageState(nextOffset = nextOffset, hasMore = hasMore)
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        unauthorizedHandled = false
        mutableState.value = PeopleUiState()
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

    private data class PageState(val nextOffset: Int, val hasMore: Boolean)

    private companion object {
        const val PAGE_SIZE = 20L
    }
}
