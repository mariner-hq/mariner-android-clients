package blue.mariner.mariner.people

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.windowPage
import blue.mariner.mariner.core.design.DistinctPages
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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

    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        mutableState.value = PeopleUiState()
    }

    private val pages = DistinctPages(PeopleItemUi::id)
    private val controls: PeopleControlUi get() = mutableState.value.controls
    private val loaded: PeopleState.Loaded? get() = mutableState.value.state as? PeopleState.Loaded

    fun load() = requestPage(null, append = false)

    fun retry() = load()

    fun refresh() = requestPage(loaded, append = false)

    fun loadMore() {
        val current = loaded ?: return
        if (!current.hasMore || current.isLoadingMore || current.isRefreshing) return
        requestPage(current, append = true)
    }

    fun setSort(sort: PeopleSortOption) {
        if (sort != controls.sort) updateControls(controls.withSort(sort))
    }

    fun setDirection(direction: PeopleSortDirection) =
        updateControls(controls.withDirection(direction))

    fun onRoleInputChange(input: String) = updateControls(controls.copy(roleInput = input))

    fun applyRoles() = updateControls(controls.applyRoles())

    fun clearRoles() {
        if (controls.roleInput.isBlank() && controls.appliedRoles.isEmpty()) return
        updateControls(controls.clearRoles())
    }

    private fun updateControls(next: PeopleControlUi) {
        val current = controls
        if (next == current) return
        mutableState.update { it.copy(controls = next) }
        // Draft text is independent of the applied query, including during an append.
        if (current.sortParam != next.sortParam ||
            current.directionParam != next.directionParam ||
            current.roleParam != next.roleParam
        ) {
            load()
        }
    }

    private fun publish(page: PeopleState) {
        mutableState.update { it.copy(state = page) }
    }

    private fun requestPage(current: PeopleState.Loaded?, append: Boolean) {
        if (sessionGateway.session.value == null) return
        requests.cancelAll()
        val query = controls
        val previous = current?.takeIf { append }
        val offset = previous?.nextOffset ?: 0
        val pending = current?.copy(
            isRefreshing = !append,
            refreshError = previous?.refreshError,
            isLoadingMore = append,
            loadMoreError = null
        )
        publish(pending ?: PeopleState.Loading)
        requests.launch { isCurrent ->
            try {
                val page = breadthGateway.people(
                    offset = offset.toLong(),
                    limit = PAGE_SIZE,
                    sort = query.sortParam,
                    direction = query.directionParam,
                    role = query.roleParam
                )
                if (!isCurrent()) return@launch
                val progress = page.windowPage(offset)
                val people = page.people.map(mapper::person)
                publish(
                    PeopleState.Loaded(
                        people = previous?.let { pages.append(it.people, people) } ?: people,
                        total = page.total,
                        nextOffset = progress.nextOffsetInt,
                        hasMore = progress.hasMore,
                        refreshError = previous?.refreshError
                    )
                )
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    publish(PeopleState.Loading)
                    requests.unauthorized()
                    return@launch
                }
                val message = when {
                    pending == null || error is MarinerError.Server && error.statusCode == 422 ->
                        errorMessages.discoveryListingMessage(error)
                    append -> context.getString(R.string.people_loadMoreFailed)
                    else -> context.getString(R.string.people_refreshFailed)
                }
                publish(
                    when {
                        pending == null -> PeopleState.Error(message)
                        append -> pending.copy(isLoadingMore = false, loadMoreError = message)
                        else -> pending.copy(isRefreshing = false, refreshError = message)
                    }
                )
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20L
    }
}
