package blue.mariner.mariner.discovery

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

private const val BROWSE_CONTROL_ANIMATION_MILLIS = 150

@Composable
internal fun BrowseQueryControls(
    query: DiscoveryQueryUi,
    mapper: SmartPlaylistUiMapper,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sortSummary = discoverySortSummary(query.sort, mapper)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrowseFilterIconButton(
                appliedCount = query.filter.appliedCount,
                onClick = onOpenFilters
            )
            BrowseSortIconButton(
                sortDescription = sortSummary,
                active = query.sort.isNonDefault(),
                onClick = onOpenSort
            )
            BrowseLayoutToggle(
                layout = query.layout,
                onSelect = onLayoutChange
            )
        }
        BrowseActiveFilterChips(
            chips = query.filter.chips,
            onRemove = onRemoveFilterChip,
            onClear = onClearFilters
        )
    }
}

@Composable
internal fun BrowseFilterIconButton(
    appliedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = if (appliedCount > 0) {
        stringResource(R.string.browse_filtersWithCount, appliedCount)
    } else {
        stringResource(R.string.browse_filters)
    }
    val active = appliedCount > 0
    Box(
        modifier = modifier
            .size(MarinerSpacing.minTouchTarget)
            .testTag("browse-filter")
    ) {
        MarinerIconButton(
            icon = MarinerIcon.Filter,
            contentDescription = label,
            onClick = onClick,
            tint = if (active) MarinerPalette.PortLight else MarinerPalette.OnSurface,
            modifier = Modifier.semantics {
                stateDescription = label
            }
        )
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(MarinerSpacing.xl)
                    .clip(CircleShape)
                    .background(MarinerPalette.PrimaryActionContainer)
                    .clearAndSetSemantics {}
            ) {
                Text(
                    text = appliedCount.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.PrimaryActionContent,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
internal fun BrowseSortIconButton(
    sortDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.browse_sort)
    Box(
        modifier = modifier
            .size(MarinerSpacing.minTouchTarget)
            .testTag("browse-sort")
    ) {
        MarinerIconButton(
            icon = MarinerIcon.Sort,
            contentDescription = label,
            onClick = onClick,
            tint = if (active) MarinerPalette.PortLight else MarinerPalette.OnSurface,
            modifier = Modifier.semantics { stateDescription = sortDescription }
        )
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(MarinerSpacing.sm)
                    .clip(CircleShape)
                    .background(MarinerPalette.PortLight)
                    .clearAndSetSemantics {}
            )
        }
    }
}

@Composable
internal fun BrowseLayoutToggle(
    layout: DiscoveryLayout,
    onSelect: (DiscoveryLayout) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Surface(
        modifier = modifier.testTag("browse-layout-toggle"),
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrowseLayoutChoiceButton(
                icon = MarinerIcon.Grid,
                label = stringResource(R.string.browse_gridView),
                selected = layout == DiscoveryLayout.Grid,
                onClick = { onSelect(DiscoveryLayout.Grid) },
                modifier = Modifier.testTag("browse-grid-choice")
            )
            BrowseLayoutChoiceButton(
                icon = MarinerIcon.List,
                label = stringResource(R.string.browse_listView),
                selected = layout == DiscoveryLayout.List,
                onClick = { onSelect(DiscoveryLayout.List) },
                modifier = Modifier.testTag("browse-list-choice")
            )
        }
    }
}

@Composable
private fun BrowseLayoutChoiceButton(
    icon: MarinerIcon,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = MarinerMotion.LocalReducedMotion.current
    val animationSpec: AnimationSpec<Color> = if (reducedMotion) {
        snap()
    } else {
        tween(BROWSE_CONTROL_ANIMATION_MILLIS)
    }
    val container by animateColorAsState(
        targetValue = if (selected) {
            MarinerPalette.SurfaceContainerHigh
        } else {
            Color.Transparent
        },
        animationSpec = animationSpec,
        label = "browseLayoutContainer"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) {
            MarinerPalette.PortLight
        } else {
            MarinerPalette.OnSurfaceVariant
        },
        animationSpec = animationSpec,
        label = "browseLayoutTint"
    )
    Box(
        modifier = modifier
            .size(MarinerSpacing.minTouchTarget)
            .background(container)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        MarinerIconGlyph(
            icon = icon,
            modifier = Modifier.size(MarinerSpacing.xxl),
            tint = tint
        )
    }
}

@Composable
internal fun BrowseActiveFilterChips(
    chips: List<DiscoveryFilterChip>,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (chips.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("browse-active-filters")
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        chips.forEach { chip ->
            val removeDescription = stringResource(
                R.string.browse_removeFilterDescription,
                chip.label
            )
            val shape = RoundedCornerShape(MarinerRadius.large)
            Surface(
                shape = shape,
                color = MarinerPalette.SurfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = MarinerSpacing.minTouchTarget)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = removeDescription,
                            onClick = { onRemove(chip.nodeId) }
                        )
                        .semantics(mergeDescendants = true) {}
                        .padding(
                            start = MarinerSpacing.md,
                            end = MarinerSpacing.sm
                        ),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = chip.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MarinerPalette.OnSurface
                    )
                    MarinerIconGlyph(
                        icon = MarinerIcon.Close,
                        modifier = Modifier.size(MarinerSpacing.lg),
                        tint = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
        TextButton(
            onClick = onClear,
            modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
            colors = ButtonDefaults.textButtonColors(
                contentColor = MarinerPalette.PortLightForeground
            ),
            contentPadding = PaddingValues(
                horizontal = MarinerSpacing.sm,
                vertical = MarinerSpacing.xs
            )
        ) {
            Text(
                text = stringResource(R.string.browse_clearAll),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
internal fun BrowseQueryRecovery(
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
        BrowseQueryControls(
            query = query,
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
