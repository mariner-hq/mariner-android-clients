package blue.mariner.mariner.smartplaylists

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.GenreLabels

@Composable
fun SmartPlaylistEditorRoute(
    playlistId: String?,
    name: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: SmartPlaylistEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val mapper = remember(context) {
        SmartPlaylistUiMapper(
            context.applicationContext,
            DiscoveryContentMapper(context.applicationContext),
            GenreLabels(context.applicationContext)
        )
    }
    LaunchedEffect(playlistId, name) { viewModel.load(playlistId, name) }
    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }
    BackHandler(enabled = state.saving) {
        // Keep the editor route in place while the saved snapshot is in flight.
    }
    SmartPlaylistEditorScreen(
        state = state,
        mapper = mapper,
        isNew = playlistId == null,
        onBack = { if (!state.saving) onBack() },
        onRetry = { viewModel.load(playlistId, name) },
        onNameChange = viewModel::onNameChange,
        onAddClause = viewModel::addClause,
        onAddGroup = viewModel::addGroup,
        onSetConjunction = viewModel::setConjunction,
        onRemoveNode = viewModel::removeNode,
        onUpdateField = viewModel::updateClauseField,
        onUpdateOperator = viewModel::updateClauseOperator,
        onTextChange = viewModel::onTextValueChange,
        onNumberChange = viewModel::onNumberValueChange,
        onBoolChange = viewModel::onBoolValueChange,
        onToggleListValue = viewModel::toggleListValue,
        onProviderChange = viewModel::updateProvider,
        onMetricChange = viewModel::updateMetric,
        onThresholdChange = viewModel::onProviderThresholdChange,
        onPersonQueryChange = viewModel::onPersonQueryChange,
        onAddSort = viewModel::addSort,
        onUpdateSortField = viewModel::updateSortField,
        onToggleSortDirection = viewModel::toggleSortDirection,
        onRemoveSort = viewModel::removeSort,
        onRetryPreview = viewModel::retryPreview,
        onSave = viewModel::save
    )
}

@Composable
fun SmartPlaylistEditorScreen(
    state: SmartPlaylistEditorUiState,
    mapper: SmartPlaylistUiMapper,
    isNew: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onNameChange: (String) -> Unit,
    onAddClause: (String) -> Unit,
    onAddGroup: (String) -> Unit,
    onSetConjunction: (String, SmartPlaylistConjunction) -> Unit,
    onRemoveNode: (String) -> Unit,
    onUpdateField: (String, SmartPlaylistRuleField) -> Unit,
    onUpdateOperator: (String, SmartPlaylistFilterOperator) -> Unit,
    onTextChange: (String, String) -> Unit,
    onNumberChange: (String, String) -> Unit,
    onBoolChange: (String, Boolean) -> Unit,
    onToggleListValue: (String, String) -> Unit,
    onProviderChange: (String, String) -> Unit,
    onMetricChange: (String, String) -> Unit,
    onThresholdChange: (String, String) -> Unit,
    onPersonQueryChange: (String) -> Unit,
    onAddSort: () -> Unit,
    onUpdateSortField: (String, SmartPlaylistSortField) -> Unit,
    onToggleSortDirection: (String) -> Unit,
    onRemoveSort: (String) -> Unit,
    onRetryPreview: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(
                if (isNew) R.string.smartPlaylists_newTitle else R.string.smartPlaylists_editTitle
            ),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when {
            state.loading -> EditorLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            state.loadError != null -> EditorError(
                message = state.loadError,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            state.draft == null -> EditorLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            else -> EditorContent(
                state = state,
                draft = state.draft,
                mapper = mapper,
                onNameChange = onNameChange,
                actions = SmartPlaylistRuleEditorActions(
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
                ),
                onAddSort = onAddSort,
                onUpdateSortField = onUpdateSortField,
                onToggleSortDirection = onToggleSortDirection,
                onRemoveSort = onRemoveSort,
                onRetryPreview = onRetryPreview,
                onSave = onSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun EditorLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = androidx.compose.ui.Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.smartPlaylists_editorLoading))
        Text(
            text = stringResource(R.string.smartPlaylists_editorLoading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun EditorError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.smartPlaylists_editorCouldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun EditorContent(
    state: SmartPlaylistEditorUiState,
    draft: SmartPlaylistDraft,
    mapper: SmartPlaylistUiMapper,
    onNameChange: (String) -> Unit,
    actions: SmartPlaylistRuleEditorActions,
    onAddSort: () -> Unit,
    onUpdateSortField: (String, SmartPlaylistSortField) -> Unit,
    onToggleSortDirection: (String) -> Unit,
    onRemoveSort: (String) -> Unit,
    onRetryPreview: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nameBlank = state.name.trim().isEmpty()
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        Text(
            text = stringResource(R.string.smartPlaylists_builderHint),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
        MarinerTextField(
            value = state.name,
            onValueChange = onNameChange,
            label = stringResource(R.string.smartPlaylists_nameLabel),
            placeholder = stringResource(R.string.smartPlaylists_namePlaceholder),
            enabled = !state.saving,
            isError = nameBlank,
            modifier = Modifier.fillMaxWidth()
        )
        if (nameBlank) {
            Text(
                text = stringResource(R.string.smartPlaylists_nameRequired),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.Error
            )
        }
        EditorSortSection(
            draft = draft,
            mapper = mapper,
            enabled = !state.saving,
            onAddSort = onAddSort,
            onUpdateSortField = onUpdateSortField,
            onToggleSortDirection = onToggleSortDirection,
            onRemoveSort = onRemoveSort
        )
        EditorPreviewSection(
            preview = state.preview,
            onRetry = onRetryPreview
        )
        MarinerSectionHeader(title = stringResource(R.string.smartPlaylists_rulesTitle))
        SmartPlaylistRuleNodeEditor(
            node = draft.root,
            index = 1,
            depth = 0,
            isRoot = true,
            lookups = state.lookups,
            personQuery = state.personQuery,
            mapper = mapper,
            actions = actions,
            enabled = !state.saving
        )
        state.saveError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.Error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        MarinerPrimaryButton(
            text = stringResource(R.string.smartPlaylists_save),
            onClick = onSave,
            enabled = !state.saving && !nameBlank,
            loading = state.saving,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorSortSection(
    draft: SmartPlaylistDraft,
    mapper: SmartPlaylistUiMapper,
    enabled: Boolean,
    onAddSort: () -> Unit,
    onUpdateSortField: (String, SmartPlaylistSortField) -> Unit,
    onToggleSortDirection: (String) -> Unit,
    onRemoveSort: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        MarinerSectionHeader(title = stringResource(R.string.smartPlaylists_sortPrimary))
        if (draft.sortRows.isEmpty()) {
            Text(
                text = stringResource(R.string.smartPlaylists_sortDefault),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.TextMuted
            )
        }
        draft.sortRows.forEach { row ->
            val field = row.field
            val label = if (field != null) {
                mapper.sortLabel(field)
            } else {
                row.originalToken.orEmpty()
            }
            val removeDescription = stringResource(
                R.string.smartPlaylists_removeSortDescription,
                label
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                if (field != null && !row.isUnfamiliar) {
                    SmartPlaylistMenuButton(
                        currentText = label,
                        options = mapper.sortFieldChoices(),
                        onSelect = { wire ->
                            SmartPlaylistSortField.parse(wire)?.let { selected ->
                                onUpdateSortField(row.id, selected)
                            }
                        },
                        enabled = enabled,
                        label = stringResource(R.string.smartPlaylists_sortFieldLabel)
                    )
                    val directionLabel = stringResource(
                        if (row.direction == SmartPlaylistSortDirection.Asc) {
                            R.string.smartPlaylists_sortDirectionAsc
                        } else {
                            R.string.smartPlaylists_sortDirectionDesc
                        }
                    )
                    val directionDescription = stringResource(
                        R.string.smartPlaylists_toggleSortDirectionDescription,
                        label
                    )
                    MarinerSecondaryButton(
                        text = directionLabel,
                        onClick = { onToggleSortDirection(row.id) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            contentDescription = directionDescription
                            stateDescription = directionLabel
                        }
                    )
                } else {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_delete),
                    onClick = { onRemoveSort(row.id) },
                    enabled = enabled,
                    destructive = true,
                    modifier = Modifier.semantics { contentDescription = removeDescription }
                )
            }
        }
        MarinerSecondaryButton(
            text = stringResource(R.string.smartPlaylists_addTiebreaker),
            onClick = onAddSort,
            enabled = enabled
        )
    }
}

@Composable
private fun EditorPreviewSection(preview: SmartPlaylistPreviewUi, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        MarinerSectionHeader(title = stringResource(R.string.smartPlaylists_previewTitle))
        when (preview) {
            SmartPlaylistPreviewUi.Idle,
            SmartPlaylistPreviewUi.Loading -> {
                Text(
                    text = stringResource(R.string.smartPlaylists_previewLoading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs),
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
            is SmartPlaylistPreviewUi.Failed -> MarinerInlineError(
                message = preview.message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry
            )
            is SmartPlaylistPreviewUi.Count -> Text(
                text = stringResource(R.string.smartPlaylists_previewCount, preview.total),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurface
            )
        }
    }
}
