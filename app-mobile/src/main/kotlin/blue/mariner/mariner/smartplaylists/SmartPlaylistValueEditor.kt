package blue.mariner.mariner.smartplaylists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartPlaylistValueEditor(
    clause: SmartPlaylistRuleClause,
    nodeId: String,
    lookups: SmartPlaylistEditorLookups,
    personQuery: String,
    mapper: SmartPlaylistUiMapper,
    actions: SmartPlaylistRuleEditorActions,
    enabled: Boolean
) {
    when (clause.field.spec.control) {
        SmartPlaylistFieldControl.Text -> {
            val text = (clause.value as? SmartPlaylistRuleValue.Text)?.value.orEmpty()
            MarinerTextField(
                value = text,
                onValueChange = { actions.onTextChange(nodeId, it) },
                label = stringResource(R.string.smartPlaylists_ruleValueLabel),
                placeholder = stringResource(R.string.smartPlaylists_ruleValuePlaceholder),
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            )
        }
        SmartPlaylistFieldControl.Number,
        SmartPlaylistFieldControl.Float -> RuleNumericField(
            clause = clause,
            nodeId = nodeId,
            decimal = clause.field.spec.control == SmartPlaylistFieldControl.Float,
            enabled = enabled,
            onValueChange = { actions.onNumberChange(nodeId, it) }
        )
        SmartPlaylistFieldControl.Bool -> {
            val boolValue = (clause.value as? SmartPlaylistRuleValue.Bool)?.value ?: false
            val labels = mapper.labels()
            val valueText = stringResource(
                if (boolValue) {
                    R.string.smartPlaylists_ruleTrue
                } else {
                    R.string.smartPlaylists_ruleFalse
                }
            )
            val description = stringResource(
                R.string.smartPlaylists_ruleFieldValueFormat,
                labels.fieldLabel(clause.field),
                valueText
            )
            MarinerSecondaryButton(
                text = valueText,
                onClick = { actions.onBoolChange(nodeId, !boolValue) },
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = description }
            )
        }
        SmartPlaylistFieldControl.List,
        SmartPlaylistFieldControl.Person -> {
            if (clause.field.spec.control == SmartPlaylistFieldControl.Person) {
                MarinerTextField(
                    value = personQuery,
                    onValueChange = actions.onPersonQueryChange,
                    label = stringResource(R.string.smartPlaylists_rulePersonSearchLabel),
                    placeholder = stringResource(
                        R.string.smartPlaylists_rulePersonSearchPlaceholder
                    ),
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                )
                if (lookups.searchLoading) {
                    Text(
                        text = stringResource(R.string.smartPlaylists_rulePersonSearchLoading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                lookups.searchError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                val currentResults = personQuery.trim().let { query ->
                    if (lookups.personResultsQuery == query) lookups.personResults else emptyList()
                }
                if (
                    !lookups.searchLoading &&
                    lookups.searchError == null &&
                    personQuery.trim().length >= 2 &&
                    currentResults.isEmpty()
                ) {
                    Text(
                        text = stringResource(R.string.smartPlaylists_rulePersonSearchEmpty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            } else if (
                (clause.field == SmartPlaylistRuleField.Genre && lookups.genresLoading) ||
                (clause.field == SmartPlaylistRuleField.Library && lookups.librariesLoading)
            ) {
                Text(
                    text = stringResource(R.string.common_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            ListValueEditor(
                clause = clause,
                nodeId = nodeId,
                lookups = lookups,
                personQuery = personQuery,
                mapper = mapper,
                enabled = enabled,
                onToggle = { value -> actions.onToggleListValue(nodeId, value) }
            )
        }
        SmartPlaylistFieldControl.ProviderScore -> ProviderScoreEditor(
            clause = clause,
            nodeId = nodeId,
            mapper = mapper,
            actions = actions,
            enabled = enabled
        )
    }
}

@Composable
private fun RuleNumericField(
    clause: SmartPlaylistRuleClause,
    nodeId: String,
    decimal: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    val initial = when (val value = clause.value) {
        is SmartPlaylistRuleValue.Number -> value.value.toString()
        is SmartPlaylistRuleValue.Float -> SmartPlaylistRuleSummary.formatNumber(value.value)
        else -> ""
    }
    var text by remember(nodeId, clause.field) { mutableStateOf(initial) }
    MarinerTextField(
        value = text,
        onValueChange = { next ->
            text = next
            onValueChange(next)
        },
        label = stringResource(R.string.smartPlaylists_ruleValueLabel),
        placeholder = stringResource(R.string.smartPlaylists_ruleValuePlaceholder),
        keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListValueEditor(
    clause: SmartPlaylistRuleClause,
    nodeId: String,
    lookups: SmartPlaylistEditorLookups,
    personQuery: String,
    mapper: SmartPlaylistUiMapper,
    enabled: Boolean,
    onToggle: (String) -> Unit
) {
    val selected = (clause.value as? SmartPlaylistRuleValue.TextList)?.values.orEmpty()
    val options = listOptions(clause.field, lookups, personQuery, mapper)
    val selectedChoices = selected.map { value ->
        SmartPlaylistChoiceUi(value, listValueLabel(clause.field, value, lookups, mapper))
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        if (selectedChoices.isNotEmpty()) {
            Text(
                text = stringResource(
                    if (clause.field == SmartPlaylistRuleField.Person) {
                        R.string.smartPlaylists_rulePersonSelected
                    } else {
                        R.string.smartPlaylists_ruleListSelected
                    }
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.TextMuted
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                selectedChoices.forEach { choice ->
                    val removeDescription = stringResource(
                        R.string.smartPlaylists_ruleListRemoveDescription,
                        choice.label
                    )
                    MarinerSecondaryButton(
                        text = choice.label,
                        onClick = { onToggle(choice.id) },
                        enabled = enabled,
                        destructive = true,
                        modifier = Modifier.semantics {
                            contentDescription = removeDescription
                        }
                    )
                }
            }
        }
        val remaining = options.filterNot { option -> selected.contains(option.id) }
        if (remaining.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                remaining.forEach { option ->
                    MarinerSecondaryButton(
                        text = option.label,
                        onClick = { onToggle(option.id) },
                        enabled = enabled
                    )
                }
            }
        }
    }
}

private fun listOptions(
    field: SmartPlaylistRuleField,
    lookups: SmartPlaylistEditorLookups,
    personQuery: String,
    mapper: SmartPlaylistUiMapper
): List<SmartPlaylistChoiceUi> = when (field) {
    SmartPlaylistRuleField.Kind -> mapper.kindChoices()
    SmartPlaylistRuleField.Genre -> lookups.genres
    SmartPlaylistRuleField.ContentRating -> mapper.contentRatingChoices()
    SmartPlaylistRuleField.Library -> lookups.libraries
    SmartPlaylistRuleField.Person -> if (
        lookups.personResultsQuery == personQuery.trim()
    ) {
        lookups.personResults
    } else {
        emptyList()
    }
    else -> emptyList()
}

private fun listValueLabel(
    field: SmartPlaylistRuleField,
    value: String,
    lookups: SmartPlaylistEditorLookups,
    mapper: SmartPlaylistUiMapper
): String = when (field) {
    SmartPlaylistRuleField.Kind -> mapper.kindLabel(value)
    SmartPlaylistRuleField.Genre ->
        lookups.genres.firstOrNull { it.id == value }?.label ?: mapper.unknownValueLabel()
    SmartPlaylistRuleField.Library ->
        lookups.libraries.firstOrNull { it.id == value }?.label ?: mapper.unknownValueLabel()
    SmartPlaylistRuleField.Person -> lookups.personNames[value] ?: mapper.unknownValueLabel()
    else -> value
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderScoreEditor(
    clause: SmartPlaylistRuleClause,
    nodeId: String,
    mapper: SmartPlaylistUiMapper,
    actions: SmartPlaylistRuleEditorActions,
    enabled: Boolean
) {
    val score = (clause.value as? SmartPlaylistRuleValue.ProviderScore)?.score
        ?: SmartPlaylistProviderScore("tmdb", "user_rating", null)
    val labels = mapper.labels()
    val initial = score.threshold?.let(SmartPlaylistRuleSummary::formatNumber).orEmpty()
    var thresholdText by remember(nodeId, clause.field) { mutableStateOf(initial) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            SmartPlaylistMenuButton(
                currentText = labels.providerLabel(score.provider),
                options = mapper.providerChoices(score.provider),
                onSelect = { actions.onProviderChange(nodeId, it) },
                enabled = enabled,
                label = stringResource(R.string.smartPlaylists_ruleProviderLabel)
            )
            SmartPlaylistMenuButton(
                currentText = labels.metricLabel(score.metric),
                options = mapper.metricChoices(score.provider, score.metric),
                onSelect = { actions.onMetricChange(nodeId, it) },
                enabled = enabled,
                label = stringResource(R.string.smartPlaylists_ruleMetricLabel)
            )
        }
        MarinerTextField(
            value = thresholdText,
            onValueChange = { next ->
                thresholdText = next
                actions.onThresholdChange(nodeId, next)
            },
            label = stringResource(R.string.smartPlaylists_ruleValueLabel),
            placeholder = stringResource(R.string.smartPlaylists_ruleValuePlaceholder),
            keyboardType = KeyboardType.Decimal,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
