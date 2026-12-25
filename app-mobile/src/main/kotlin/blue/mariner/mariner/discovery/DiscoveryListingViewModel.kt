package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleEditorActions
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Shared listing policy. Each route owns its requests, jobs and response generations. */
abstract class DiscoveryListingViewModel<S> internal constructor(
    initial: S,
    private val queryOf: (S) -> DiscoveryQueryUi,
    private val withQuery: (S, DiscoveryQueryUi) -> S,
    private val sessionGateway: SessionGateway,
    breadthGateway: DiscoveryBreadthGateway,
    discoveryGateway: DiscoveryGateway,
    mapper: SmartPlaylistUiMapper,
    context: Context
) : ViewModel() {
    protected val mutableState = MutableStateFlow(initial)
    val uiState: StateFlow<S> = mutableState.asStateFlow()
    internal val query: DiscoveryQueryUi get() = queryOf(mutableState.value)
    private val defaultToken = queryOf(initial).sort.defaultToken
    private var unauthorizedHandled = false

    internal val filterController = DiscoveryFilterController(
        scope = viewModelScope,
        mapper = mapper,
        breadthGateway = breadthGateway,
        discoveryGateway = discoveryGateway,
        failureMessage = context.getString(R.string.smartPlaylists_rulePersonSearchFailed),
        lookupFailureMessage = context.getString(R.string.browse_lookupFailed),
        currentAccount = ::currentAccount,
        onUnauthorized = ::handleUnauthorizedOnce
    )

    internal val filterActions = DiscoveryFilterSheetActions(
        onDismiss = ::closeFilters,
        onClear = ::clearFilterSheet,
        onApply = ::applyFilter,
        rules = SmartPlaylistRuleEditorActions(
            onSetConjunction = ::setFilterConjunction,
            onAddClause = ::addFilterClause,
            onAddGroup = ::addFilterGroup,
            onRemoveNode = ::removeFilterNode,
            onUpdateField = ::updateFilterField,
            onUpdateOperator = ::updateFilterOperator,
            onTextChange = ::onFilterTextChange,
            onNumberChange = ::onFilterNumberChange,
            onBoolChange = ::onFilterBoolChange,
            onToggleListValue = ::toggleFilterListValue,
            onProviderChange = ::updateFilterProvider,
            onMetricChange = ::updateFilterMetric,
            onThresholdChange = ::onFilterThresholdChange,
            onPersonQueryChange = ::onPersonQueryChange
        ),
        onRetryLookups = ::retryFilterLookups
    )

    protected fun listingRequest(scope: BrowseScope, limit: Long, cursor: String?, offset: Long) =
        BrowseRequest(
            scope = scope,
            sorts = query.sort.tokens,
            cursor = cursor,
            offset = offset.takeIf { cursor == null },
            limit = limit,
            filter = filterController.appliedFilter.compiledFilter
        )

    protected abstract fun reloadQuery()

    /** Start after route-specific jobs and generation counters have been initialized. */
    protected fun observeListing(onAccountChanged: () -> Unit) {
        var observedAccount = currentAccount()
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    unauthorizedHandled = false
                    filterController.reset()
                    onAccountChanged()
                }
            }
        }
        viewModelScope.launch {
            filterController.ui.collect { filter -> updateQuery { it.copy(filter = filter) } }
        }
    }

    private fun updateQuery(change: (DiscoveryQueryUi) -> DiscoveryQueryUi) {
        mutableState.update { state -> withQuery(state, change(queryOf(state))) }
    }

    internal fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    protected fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    fun openFilters() = filterController.openSheet()

    fun closeFilters() = filterController.closeSheet()

    fun clearFilterSheet() = filterController.clearSheet()

    fun applyFilter() {
        if (filterController.applySheet()) reloadQuery()
    }

    fun clearFilters() {
        if (filterController.clearApplied()) reloadQuery()
    }

    fun resetQuery() {
        val clearedFilter = filterController.clearApplied()
        val defaultSort = DiscoverySortDraft.fromTokens(
            tokens = emptyList(),
            defaultToken = defaultToken
        )
        val resetSort = query.sort.tokens != defaultSort.tokens
        if (resetSort) {
            updateQuery { it.copy(sort = defaultSort) }
        }
        if (clearedFilter || resetSort) reloadQuery()
    }

    fun retryFilterLookups() = filterController.retryLookups()

    fun removeFilterChip(nodeId: String) {
        if (filterController.removeChip(nodeId)) reloadQuery()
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
            defaultToken = defaultToken
        )
        if (updated.tokens == query.sort.tokens) return
        updateQuery { it.copy(sort = updated) }
        reloadQuery()
    }

    fun setLayout(layout: DiscoveryLayout) {
        if (query.layout == layout) return
        updateQuery { it.copy(layout = layout) }
    }
}
