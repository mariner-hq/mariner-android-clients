package blue.mariner.mariner.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.smartplaylists.SmartPlaylistSortDirection
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoverySortSheet(
    sort: DiscoverySortDraft,
    mapper: SmartPlaylistUiMapper,
    onDismiss: () -> Unit,
    onApply: (DiscoverySortDraft) -> Unit
) {
    var draft by remember(sort.defaultToken, sort.tokens) { mutableStateOf(sort) }
    val defaultTokens = remember(draft.defaultToken) {
        DiscoverySortDraft.fromTokens(emptyList(), draft.defaultToken).tokens
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MarinerPalette.Background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                MarinerTopBar(
                    title = stringResource(R.string.browse_sort),
                    actionText = stringResource(R.string.common_close),
                    onAction = onDismiss
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    draft.rows.forEachIndexed { index, row ->
                        SortRowEditor(
                            index = index,
                            row = row,
                            draft = draft,
                            mapper = mapper,
                            onChange = { draft = it }
                        )
                    }
                    MarinerSecondaryButton(
                        text = stringResource(R.string.browse_sortAddTiebreaker),
                        onClick = { draft = draft.addTiebreaker() },
                        enabled = draft.canAddTiebreaker,
                        modifier = Modifier.fillMaxWidth()
                    )
                    MarinerSecondaryButton(
                        text = stringResource(R.string.browse_sortReset),
                        onClick = { draft = draft.reset() },
                        enabled = draft.tokens != defaultTokens,
                        modifier = Modifier.fillMaxWidth()
                    )
                    MarinerPrimaryButton(
                        text = stringResource(R.string.browse_apply),
                        onClick = { onApply(draft.normalized()) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SortRowEditor(
    index: Int,
    row: blue.mariner.mariner.smartplaylists.SmartPlaylistSortRow,
    draft: DiscoverySortDraft,
    mapper: SmartPlaylistUiMapper,
    onChange: (DiscoverySortDraft) -> Unit
) {
    val levelLabel = stringResource(
        if (index == 0) R.string.browse_sortPrimary else R.string.browse_sortThenBy
    )
    val field = row.field
    val fieldLabel = if (field != null) {
        mapper.sortLabel(field)
    } else {
        row.originalToken.orEmpty()
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            Text(
                text = levelLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.TextMuted,
                modifier = Modifier.semantics { heading() }
            )
            if (field == null || row.isUnfamiliar) {
                Text(
                    text = stringResource(
                        R.string.browse_sortUnknownToken,
                        fieldLabel
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                if (field != null && !row.isUnfamiliar) {
                    val options = draft.availableFields(index).map { choice ->
                        DiscoveryChoice(
                            id = choice.wire,
                            label = mapper.sortLabel(choice),
                            selected = choice == field
                        )
                    }
                    DiscoveryMenuButton(
                        currentText = fieldLabel,
                        options = options,
                        onSelect = { wire ->
                            blue.mariner.mariner.smartplaylists.SmartPlaylistSortField
                                .parse(wire)?.let { selected ->
                                    onChange(draft.setField(index, selected))
                                }
                        },
                        label = stringResource(R.string.browse_sortFieldLabel)
                    )
                    val directionLabel = stringResource(
                        if (row.direction == SmartPlaylistSortDirection.Asc) {
                            R.string.browse_sortAscending
                        } else {
                            R.string.browse_sortDescending
                        }
                    )
                    val directionDescription = stringResource(
                        R.string.browse_toggleSortDirectionDescription,
                        fieldLabel
                    )
                    MarinerSecondaryButton(
                        text = directionLabel,
                        onClick = { onChange(draft.toggleDirection(index)) },
                        modifier = Modifier.semantics {
                            contentDescription = directionDescription
                            stateDescription = directionLabel
                        }
                    )
                }
                if (draft.canRemove(index)) {
                    val removeDescription = stringResource(
                        R.string.browse_removeSortDescription,
                        fieldLabel
                    )
                    MarinerSecondaryButton(
                        text = stringResource(R.string.common_delete),
                        onClick = { onChange(draft.remove(index)) },
                        destructive = true,
                        modifier = Modifier.semantics {
                            contentDescription = removeDescription
                        }
                    )
                }
            }
        }
    }
}
