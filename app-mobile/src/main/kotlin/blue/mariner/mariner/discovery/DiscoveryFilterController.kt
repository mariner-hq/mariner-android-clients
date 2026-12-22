package blue.mariner.mariner.discovery

import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shared controller for the discovery filter applied to a listing and the
 * transient filter sheet draft. It owns lookups and validation, exposes the
 * immutable [DiscoveryFilterUi], and leaves reload/paging decisions to each
 * screen view model so request fencing stays with the listing.
 */
internal class DiscoveryFilterController(
    scope: CoroutineScope,
    private val mapper: SmartPlaylistUiMapper,
    breadthGateway: DiscoveryBreadthGateway,
    discoveryGateway: DiscoveryGateway,
    failureMessage: String,
    lookupFailureMessage: String,
    currentAccount: () -> AccountIdentity?,
    onUnauthorized: () -> Unit
) {
    private val lookupStore = DiscoveryFilterLookupStore(
        breadthGateway = breadthGateway,
        discoveryGateway = discoveryGateway,
        mapper = mapper,
        failureMessage = failureMessage,
        lookupFailureMessage = lookupFailureMessage,
        scope = scope,
        currentAccount = currentAccount,
        onUnauthorized = onUnauthorized
    )
    private val mutableApplied = MutableStateFlow(DiscoveryFilterDraft.empty())
    private val mutableSheet = MutableStateFlow<DiscoveryFilterDraft?>(null)
    private val mutableUi = MutableStateFlow(DiscoveryFilterUi())
    val ui: StateFlow<DiscoveryFilterUi> = mutableUi.asStateFlow()

    val appliedFilter: DiscoveryFilterDraft
        get() = mutableApplied.value

    init {
        scope.launch {
            lookupStore.state.collect { refreshUi() }
        }
        refreshUi()
    }

    fun reset() {
        lookupStore.reset()
        mutableApplied.value = DiscoveryFilterDraft.empty()
        mutableSheet.value = null
        refreshUi()
    }

    fun openSheet() {
        mutableSheet.value = mutableApplied.value
        lookupStore.loadLookups()
        refreshUi()
    }

    fun retryLookups() {
        lookupStore.retryLookups()
        refreshUi()
    }

    fun closeSheet() {
        mutableSheet.value = null
        lookupStore.clearPersonSearch()
        refreshUi()
    }

    fun clearSheet() {
        if (mutableSheet.value != null) {
            mutableSheet.value = DiscoveryFilterDraft.empty()
            refreshUi()
        }
    }

    fun applySheet(): Boolean {
        val sheet = mutableSheet.value ?: return false
        if (!sheet.canApply()) return false
        val normalized = sheet.normalized()
        val current = mutableApplied.value
        val changed = normalized.compiledFilter != current.compiledFilter
        if (changed) {
            mutableApplied.value = normalized
            lookupStore.ensurePersonNames(normalized.compiledFilter)
        }
        mutableSheet.value = null
        lookupStore.clearPersonSearch()
        refreshUi()
        return changed
    }

    fun clearApplied(): Boolean {
        if (mutableApplied.value.isEmpty) return false
        mutableApplied.value = DiscoveryFilterDraft.empty()
        refreshUi()
        return true
    }

    fun removeChip(nodeId: String): Boolean {
        val updated = mutableApplied.value.removeNode(nodeId)
        if (updated == mutableApplied.value) return false
        mutableApplied.value = updated
        refreshUi()
        return true
    }

    fun addClause(groupId: String) = editSheet { it.addClause(groupId) }

    fun addGroup(groupId: String) = editSheet { it.addGroup(groupId) }

    fun setConjunction(groupId: String, conjunction: SmartPlaylistConjunction) =
        editSheet { it.setConjunction(groupId, conjunction) }

    fun removeNode(nodeId: String) = editSheet { it.removeNode(nodeId) }

    fun updateField(nodeId: String, field: SmartPlaylistRuleField) =
        editSheet { it.updateField(nodeId, field) }

    fun updateOperator(nodeId: String, operator: SmartPlaylistFilterOperator) =
        editSheet { it.updateOperator(nodeId, operator) }

    fun onTextChange(nodeId: String, text: String) = editSheet { it.withText(nodeId, text) }

    fun onNumberChange(nodeId: String, text: String) = editSheet { it.withNumber(nodeId, text) }

    fun onBoolChange(nodeId: String, value: Boolean) = editSheet { it.withBool(nodeId, value) }

    fun toggleListValue(nodeId: String, value: String) =
        editSheet { it.toggleListValue(nodeId, value) }

    fun updateProvider(nodeId: String, provider: String) =
        editSheet { it.withProvider(nodeId, provider) }

    fun updateMetric(nodeId: String, metric: String) = editSheet { it.withMetric(nodeId, metric) }

    fun onProviderThresholdChange(nodeId: String, text: String) =
        editSheet { it.withProviderThreshold(nodeId, text) }

    fun onPersonQueryChange(query: String) {
        lookupStore.onPersonQueryChange(query)
        refreshUi()
    }

    private fun editSheet(transform: (DiscoveryFilterDraft) -> DiscoveryFilterDraft) {
        val current = mutableSheet.value ?: return
        val updated = transform(current)
        if (updated != current) {
            mutableSheet.value = updated
            refreshUi()
        }
    }

    private fun refreshUi() {
        val applied = mutableApplied.value
        val sheet = mutableSheet.value
        val lookup = lookupStore.state.value
        val chips = DiscoveryFilterChips.build(
            filter = applied,
            labels = mapper.labels(),
            lookups = lookup.lookupNames
        )
        mutableUi.value = DiscoveryFilterUi(
            applied = applied,
            chips = chips,
            appliedCount = chips.size,
            sheetDraft = sheet,
            sheetIssues = sheet?.validationIssues().orEmpty(),
            lookup = lookup
        )
    }
}
