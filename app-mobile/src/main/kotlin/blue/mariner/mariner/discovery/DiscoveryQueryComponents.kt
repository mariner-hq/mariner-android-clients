package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.smartplaylists.SmartPlaylistSortDirection
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

/** One selectable option in the accessible dropdown control. */
internal data class DiscoveryChoice(
    val id: String,
    val label: String,
    val selected: Boolean = false
)

@Composable
internal fun DiscoveryMenuButton(
    currentText: String,
    options: List<DiscoveryChoice>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val description = if (label != null) {
        stringResource(R.string.browse_controlValueFormat, label, currentText)
    } else {
        currentText
    }
    Box(modifier = modifier) {
        MarinerSecondaryButton(
            text = currentText,
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = description
                stateDescription = currentText
            }
        )
        DropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    modifier = Modifier
                        .heightIn(min = MarinerSpacing.minTouchTarget)
                        .semantics {
                            this.selected = option.selected
                            role = Role.RadioButton
                        },
                    text = {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MarinerPalette.OnSurface
                        )
                    },
                    trailingIcon = if (option.selected) {
                        { MarinerIconGlyph(MarinerIcon.Check) }
                    } else {
                        null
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
internal fun rememberSmartPlaylistUiMapper(): SmartPlaylistUiMapper {
    val context = LocalContext.current
    return remember(context.applicationContext) {
        SmartPlaylistUiMapper(
            context.applicationContext,
            DiscoveryContentMapper(context.applicationContext),
            GenreLabels(context.applicationContext)
        )
    }
}

@Composable
internal fun discoverySortSummary(sort: DiscoverySortDraft, mapper: SmartPlaylistUiMapper): String {
    val row = sort.primary
    val field = row.field
    val fieldLabel = if (field != null) {
        mapper.sortLabel(field)
    } else {
        row.originalToken.orEmpty()
    }
    val directionLabel = stringResource(
        if (row.direction == SmartPlaylistSortDirection.Asc) {
            R.string.browse_sortAscending
        } else {
            R.string.browse_sortDescending
        }
    )
    if (field == null) return fieldLabel
    return listOf(fieldLabel, directionLabel).joinToString(
        stringResource(R.string.common_listSeparator)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoveryLayoutToggle(
    layout: DiscoveryLayout,
    onSelect: (DiscoveryLayout) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridLabel = stringResource(R.string.browse_gridView)
    val listLabel = stringResource(R.string.browse_listView)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        LayoutChoiceButton(
            label = gridLabel,
            selected = layout == DiscoveryLayout.Grid,
            onClick = { onSelect(DiscoveryLayout.Grid) }
        )
        LayoutChoiceButton(
            label = listLabel,
            selected = layout == DiscoveryLayout.List,
            onClick = { onSelect(DiscoveryLayout.List) }
        )
    }
}

@Composable
private fun LayoutChoiceButton(label: String, selected: Boolean, onClick: () -> Unit) {
    val modifier = Modifier.semantics {
        role = Role.RadioButton
        this.selected = selected
    }
    if (selected) {
        MarinerPrimaryButton(
            text = label,
            onClick = onClick,
            modifier = modifier
        )
    } else {
        MarinerSecondaryButton(
            text = label,
            onClick = onClick,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoveryActiveFilterChipRow(
    chips: List<DiscoveryFilterChip>,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (chips.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        chips.forEach { chip ->
            val removeDescription = stringResource(
                R.string.browse_removeFilterDescription,
                chip.label
            )
            MarinerSecondaryButton(
                text = chip.label,
                onClick = { onRemove(chip.nodeId) },
                modifier = Modifier.semantics { contentDescription = removeDescription }
            )
        }
        MarinerSecondaryButton(
            text = stringResource(R.string.browse_clearAll),
            onClick = onClear
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoveryQueryBar(
    filter: DiscoveryFilterUi,
    sort: DiscoverySortDraft,
    layout: DiscoveryLayout,
    mapper: SmartPlaylistUiMapper,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sortSummary = discoverySortSummary(sort, mapper)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            DiscoveryFilterButton(
                appliedCount = filter.appliedCount,
                onClick = onOpenFilters
            )
            DiscoverySortButton(
                sortDescription = sortSummary,
                onClick = onOpenSort
            )
            DiscoveryLayoutToggle(
                layout = layout,
                onSelect = onLayoutChange
            )
        }
        DiscoveryActiveFilterChipRow(
            chips = filter.chips,
            onRemove = onRemoveFilterChip,
            onClear = onClearFilters
        )
    }
}

@Composable
internal fun DiscoveryQueryRecovery(
    query: DiscoveryQueryUi,
    mapper: SmartPlaylistUiMapper,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    onResetQuery: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!query.needsQueryRecovery) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        DiscoveryQueryBar(
            filter = query.filter,
            sort = query.sort,
            layout = query.layout,
            mapper = mapper,
            onOpenFilters = onOpenFilters,
            onOpenSort = onOpenSort,
            onLayoutChange = onLayoutChange,
            onRemoveFilterChip = onRemoveFilterChip,
            onClearFilters = onClearFilters
        )
        MarinerSecondaryButton(
            text = stringResource(R.string.browse_clearFilters),
            onClick = onResetQuery,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun DiscoveryFilterButton(
    appliedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val text = if (appliedCount > 0) {
        stringResource(R.string.browse_filtersWithCount, appliedCount)
    } else {
        stringResource(R.string.browse_filters)
    }
    MarinerSecondaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = text
            stateDescription = text
        }
    )
}

@Composable
internal fun DiscoverySortButton(
    sortDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.browse_sort)
    MarinerSecondaryButton(
        text = label,
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = label
            stateDescription = sortDescription
        }
    )
}
