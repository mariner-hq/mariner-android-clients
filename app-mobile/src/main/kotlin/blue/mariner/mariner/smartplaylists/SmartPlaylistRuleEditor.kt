package blue.mariner.mariner.smartplaylists

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/** Callbacks for every editable rule-tree and value interaction. */
data class SmartPlaylistRuleEditorActions(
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
    val onPersonQueryChange: (String) -> Unit
)

@Composable
internal fun SmartPlaylistMenuButton(
    currentText: String,
    options: List<SmartPlaylistChoiceUi>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        MarinerSecondaryButton(
            text = currentText,
            onClick = { expanded = true },
            modifier = if (label != null) {
                Modifier.semantics { contentDescription = label }
            } else {
                Modifier
            }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
                    text = {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MarinerPalette.OnSurface
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(option.id)
                    }
                )
            }
        }
    }
}

@Composable
internal fun SmartPlaylistRuleNodeEditor(
    node: SmartPlaylistRuleNode,
    index: Int,
    depth: Int,
    isRoot: Boolean,
    lookups: SmartPlaylistEditorLookups,
    personQuery: String,
    mapper: SmartPlaylistUiMapper,
    actions: SmartPlaylistRuleEditorActions,
    modifier: Modifier = Modifier
) {
    when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Clause -> SmartPlaylistClauseEditor(
            clause = kind.clause,
            nodeId = node.id,
            index = index,
            lookups = lookups,
            personQuery = personQuery,
            mapper = mapper,
            actions = actions,
            modifier = modifier
        )
        is SmartPlaylistRuleNode.Kind.Group -> SmartPlaylistGroupEditor(
            nodeId = node.id,
            group = kind.group,
            index = index,
            depth = depth,
            isRoot = isRoot,
            lookups = lookups,
            personQuery = personQuery,
            mapper = mapper,
            actions = actions,
            modifier = modifier
        )
        is SmartPlaylistRuleNode.Kind.Opaque -> OpaqueRuleRow(
            index = index,
            onRemove = { actions.onRemoveNode(node.id) },
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartPlaylistGroupEditor(
    nodeId: String,
    group: SmartPlaylistRuleGroup,
    index: Int,
    depth: Int,
    isRoot: Boolean,
    lookups: SmartPlaylistEditorLookups,
    personQuery: String,
    mapper: SmartPlaylistUiMapper,
    actions: SmartPlaylistRuleEditorActions,
    modifier: Modifier = Modifier
) {
    val canAddNestedGroup = depth < SmartPlaylistDraft.MAXIMUM_GROUP_DEPTH
    val indent = if (depth > 0) {
        Modifier.padding(start = MarinerSpacing.sm * depth.coerceAtMost(7))
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(indent),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                if (group.conjunction == SmartPlaylistConjunction.And) {
                    MarinerPrimaryButton(
                        text = stringResource(R.string.smartPlaylists_ruleGroupAnd),
                        onClick = {
                            actions.onSetConjunction(nodeId, SmartPlaylistConjunction.And)
                        }
                    )
                    MarinerSecondaryButton(
                        text = stringResource(R.string.smartPlaylists_ruleGroupOr),
                        onClick = {
                            actions.onSetConjunction(nodeId, SmartPlaylistConjunction.Or)
                        }
                    )
                } else {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.smartPlaylists_ruleGroupAnd),
                        onClick = {
                            actions.onSetConjunction(nodeId, SmartPlaylistConjunction.And)
                        }
                    )
                    MarinerPrimaryButton(
                        text = stringResource(R.string.smartPlaylists_ruleGroupOr),
                        onClick = {
                            actions.onSetConjunction(nodeId, SmartPlaylistConjunction.Or)
                        }
                    )
                }
                if (!isRoot) {
                    val removeDescription = stringResource(
                        R.string.smartPlaylists_removeGroupDescription,
                        index
                    )
                    MarinerSecondaryButton(
                        text = stringResource(R.string.common_delete),
                        onClick = { actions.onRemoveNode(nodeId) },
                        destructive = true,
                        modifier = Modifier.semantics {
                            contentDescription = removeDescription
                        }
                    )
                }
            }
            if (group.children.isEmpty()) {
                Text(
                    text = stringResource(R.string.smartPlaylists_ruleEmptyGroup),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            } else {
                group.children.forEachIndexed { childIndex, child ->
                    SmartPlaylistRuleNodeEditor(
                        node = child,
                        index = childIndex + 1,
                        depth = depth + 1,
                        isRoot = false,
                        lookups = lookups,
                        personQuery = personQuery,
                        mapper = mapper,
                        actions = actions
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerSecondaryButton(
                    text = stringResource(R.string.smartPlaylists_addClause),
                    onClick = { actions.onAddClause(nodeId) }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.smartPlaylists_addGroup),
                    onClick = { actions.onAddGroup(nodeId) },
                    enabled = canAddNestedGroup
                )
            }
            if (!canAddNestedGroup) {
                Text(
                    text = stringResource(R.string.smartPlaylists_ruleGroupLimitReached),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartPlaylistClauseEditor(
    clause: SmartPlaylistRuleClause,
    nodeId: String,
    index: Int,
    lookups: SmartPlaylistEditorLookups,
    personQuery: String,
    mapper: SmartPlaylistUiMapper,
    actions: SmartPlaylistRuleEditorActions,
    modifier: Modifier = Modifier
) {
    val labels = mapper.labels()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                SmartPlaylistMenuButton(
                    currentText = labels.fieldLabel(clause.field),
                    options = mapper.fieldChoices(),
                    onSelect = { wire ->
                        SmartPlaylistRuleField.parse(wire)?.let { field ->
                            actions.onUpdateField(nodeId, field)
                        }
                    },
                    label = stringResource(R.string.smartPlaylists_ruleFieldLabel)
                )
                if (clause.field.spec.operators.isNotEmpty()) {
                    SmartPlaylistMenuButton(
                        currentText = labels.operatorLabel(clause.filterOperator),
                        options = clause.field.spec.operators.map { operator ->
                            SmartPlaylistChoiceUi(
                                id = operator.wire,
                                label = labels.operatorLabel(operator)
                            )
                        },
                        onSelect = { wire ->
                            SmartPlaylistFilterOperator.parse(wire)?.let { operator ->
                                actions.onUpdateOperator(nodeId, operator)
                            }
                        },
                        label = stringResource(R.string.smartPlaylists_ruleOperatorLabel)
                    )
                }
                val removeDescription = stringResource(
                    R.string.smartPlaylists_removeRuleDescription,
                    index
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_delete),
                    onClick = { actions.onRemoveNode(nodeId) },
                    destructive = true,
                    modifier = Modifier.semantics {
                        contentDescription = removeDescription
                    }
                )
            }
            SmartPlaylistValueEditor(
                clause = clause,
                nodeId = nodeId,
                lookups = lookups,
                personQuery = personQuery,
                mapper = mapper,
                actions = actions
            )
        }
    }
}

@Composable
private fun OpaqueRuleRow(index: Int, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val removeDescription = stringResource(R.string.smartPlaylists_removeRuleDescription, index)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.smartPlaylists_ruleUnsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.common_delete),
                onClick = onRemove,
                destructive = true,
                modifier = Modifier.semantics { contentDescription = removeDescription }
            )
        }
    }
}
