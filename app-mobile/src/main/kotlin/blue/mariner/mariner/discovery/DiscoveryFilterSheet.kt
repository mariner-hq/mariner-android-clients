package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleEditorActions
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNodeEditor
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

/** Callbacks for the shared discovery filter sheet. */
data class DiscoveryFilterSheetActions(
    val onDismiss: () -> Unit,
    val onClear: () -> Unit,
    val onApply: () -> Unit,
    val onSetConjunction: (String, SmartPlaylistConjunction) -> Unit,
    val onAddClause: (String) -> Unit,
    val onAddGroup: (String) -> Unit,
    val onRemoveNode: (String) -> Unit,
    val onUpdateField: (String, SmartPlaylistRuleField) -> Unit,
    val onUpdateOperator: (String, SmartPlaylistFilterOperator) -> Unit,
    val onTextChange: (String, String) -> Unit,
    val onNumberChange: (String, String) -> Unit,
    val onBoolChange: (String, Boolean) -> Unit,
    val onToggleListValue: (String, String) -> Unit,
    val onProviderChange: (String, String) -> Unit,
    val onMetricChange: (String, String) -> Unit,
    val onThresholdChange: (String, String) -> Unit,
    val onPersonQueryChange: (String) -> Unit,
    val onRetryLookups: () -> Unit = {}
) {
    fun ruleActions(): SmartPlaylistRuleEditorActions = SmartPlaylistRuleEditorActions(
        onSetConjunction = onSetConjunction,
        onAddClause = onAddClause,
        onAddGroup = onAddGroup,
        onRemoveNode = onRemoveNode,
        onUpdateField = onUpdateField,
        onUpdateOperator = onUpdateOperator,
        onTextChange = onTextChange,
        onNumberChange = onNumberChange,
        onBoolChange = onBoolChange,
        onToggleListValue = onToggleListValue,
        onProviderChange = onProviderChange,
        onMetricChange = onMetricChange,
        onThresholdChange = onThresholdChange,
        onPersonQueryChange = onPersonQueryChange
    )
}

@Composable
internal fun DiscoveryFilterSheet(
    draft: DiscoveryFilterDraft,
    issues: List<DiscoveryFilterValidationIssue>,
    lookup: DiscoveryFilterLookupUi,
    mapper: SmartPlaylistUiMapper,
    actions: DiscoveryFilterSheetActions
) {
    Dialog(
        onDismissRequest = actions.onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MarinerPalette.Background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                MarinerTopBar(
                    title = stringResource(R.string.browse_filters),
                    actionText = stringResource(R.string.common_close),
                    onAction = actions.onDismiss
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
                ) {
                    Text(
                        text = stringResource(
                            R.string.browse_appliedFilterCount,
                            draft.appliedCount
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (draft.appliedCount > 0) {
                            MarinerPalette.PortLight
                        } else {
                            MarinerPalette.TextMuted
                        },
                        modifier = Modifier.semantics { heading() }
                    )
                    lookup.lookupsError?.takeIf { it.isNotBlank() }?.let { message ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MarinerPalette.Error
                            )
                            MarinerSecondaryButton(
                                text = stringResource(R.string.common_tryAgain),
                                onClick = actions.onRetryLookups,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (issues.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                        ) {
                            issues.forEach { issue ->
                                Text(
                                    text = validationMessage(issue, mapper),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MarinerPalette.Error
                                )
                            }
                        }
                    }
                    SmartPlaylistRuleNodeEditor(
                        node = draft.root,
                        index = 1,
                        depth = 0,
                        isRoot = true,
                        lookups = lookup.lookups,
                        personQuery = lookup.personQuery,
                        mapper = mapper,
                        actions = actions.ruleActions(),
                        enabled = true
                    )
                    MarinerSecondaryButton(
                        text = stringResource(R.string.browse_clearAll),
                        onClick = actions.onClear,
                        enabled = draft.hasRules,
                        modifier = Modifier.fillMaxWidth()
                    )
                    MarinerPrimaryButton(
                        text = stringResource(R.string.browse_apply),
                        onClick = actions.onApply,
                        enabled = issues.isEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
internal fun validationMessage(
    issue: DiscoveryFilterValidationIssue,
    mapper: SmartPlaylistUiMapper
): String {
    val field = issue.field?.let { mapper.fieldLabel(it) }
    return when (issue) {
        is DiscoveryFilterValidationIssue.IncompleteClause -> stringResource(
            R.string.browse_validationIncomplete,
            field ?: ""
        )
        is DiscoveryFilterValidationIssue.UnsupportedOperator -> stringResource(
            R.string.browse_validationUnsupportedOperator,
            field ?: ""
        )
        is DiscoveryFilterValidationIssue.InvalidValue -> if (
            issue.field == SmartPlaylistRuleField.ProviderScore
        ) {
            stringResource(R.string.browse_validationProviderScore)
        } else {
            stringResource(R.string.browse_validationInvalidValue, field ?: "")
        }
        is DiscoveryFilterValidationIssue.ListTooLong -> stringResource(
            R.string.browse_validationListTooLong,
            field ?: ""
        )
        DiscoveryFilterValidationIssue.GroupTooDeep ->
            stringResource(R.string.browse_validationGroupTooDeep)
        DiscoveryFilterValidationIssue.GroupTooWide ->
            stringResource(R.string.browse_validationGroupTooWide)
        DiscoveryFilterValidationIssue.UnsupportedRule ->
            stringResource(R.string.browse_validationUnsupportedRule)
    }
}
