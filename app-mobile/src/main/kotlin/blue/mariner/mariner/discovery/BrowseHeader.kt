package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerBackButton
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

internal fun DiscoverySortDraft.isNonDefault(): Boolean =
    tokens != DiscoverySortDraft.fromTokens(emptyList(), defaultToken).tokens

/**
 * One unified adaptive Browse header: back, title, muted type/count caption,
 * trailing refresh/filter/sort actions and a compact segmented layout
 * selector. Wide and landscape headers keep a single row; narrow, RTL and
 * large-text headers stack the same action group below the title instead of
 * letting controls scatter across FlowRow wraps.
 */
@Composable
internal fun BrowseHeader(
    title: String,
    typeLabel: String,
    countLabel: String,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    query: DiscoveryQueryUi,
    mapper: SmartPlaylistUiMapper,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier
) {
    val refreshDescription = stringResource(R.string.browse_refreshDescription)
    val backDescription = stringResource(R.string.common_back)
    val sortSummary = discoverySortSummary(query.sort, mapper)
    val layoutDirection = LocalLayoutDirection.current
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("browse-header")
            .padding(
                horizontal = horizontalPadding,
                vertical = MarinerSpacing.xs
            )
    ) {
        val headerWidth = maxWidth
        val singleRow = BrowseLayoutMetrics.usesSingleRowHeader(headerWidth, fontScale)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            if (singleRow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowseHeaderBack(backDescription, onBack, layoutDirection)
                    BrowseHeaderTitle(
                        title = title,
                        typeLabel = typeLabel,
                        countLabel = countLabel,
                        modifier = Modifier.weight(1f)
                    )
                    BrowseHeaderActions(
                        availableWidth = headerWidth - MarinerSpacing.minTouchTarget * 4,
                        isRefreshing = isRefreshing,
                        onRefresh = onRefresh,
                        refreshDescription = refreshDescription,
                        query = query,
                        sortSummary = sortSummary,
                        onOpenFilters = onOpenFilters,
                        onOpenSort = onOpenSort,
                        onLayoutChange = onLayoutChange
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowseHeaderBack(backDescription, onBack, layoutDirection)
                    BrowseHeaderTitle(
                        title = title,
                        typeLabel = typeLabel,
                        countLabel = countLabel,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowseHeaderActions(
                        availableWidth = headerWidth,
                        modifier = Modifier.fillMaxWidth(),
                        isRefreshing = isRefreshing,
                        onRefresh = onRefresh,
                        refreshDescription = refreshDescription,
                        query = query,
                        sortSummary = sortSummary,
                        onOpenFilters = onOpenFilters,
                        onOpenSort = onOpenSort,
                        onLayoutChange = onLayoutChange
                    )
                }
            }
            BrowseActiveFilterChips(
                chips = query.filter.chips,
                onRemove = onRemoveFilterChip,
                onClear = onClearFilters
            )
        }
    }
}

@Composable
private fun BrowseHeaderBack(
    description: String,
    onBack: () -> Unit,
    layoutDirection: LayoutDirection
) {
    MarinerBackButton(
        contentDescription = description,
        onClick = onBack,
        layoutDirection = layoutDirection
    )
}

@Composable
private fun BrowseHeaderTitle(
    title: String,
    typeLabel: String,
    countLabel: String,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs / 2f)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.TextFoam,
            modifier = Modifier.semantics { heading() }
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (typeLabel.isNotBlank()) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.TextMuted
                )
                if (separator.isNotBlank()) {
                    Text(
                        text = separator,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.TextMuted,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
            }
            Text(
                text = countLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextMuted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
private fun BrowseHeaderActions(
    availableWidth: Dp,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    refreshDescription: String,
    query: DiscoveryQueryUi,
    sortSummary: String,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    modifier: Modifier = Modifier
) {
    val count = query.filter.appliedCount
    val filters = if (count > 0) {
        stringResource(R.string.browse_filtersWithCount, count)
    } else {
        stringResource(R.string.browse_filters)
    }
    val sort = stringResource(R.string.browse_sort)
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    // Reserve refresh, both layout choices and the three gaps before adding labels.
    val sortActive = query.sort.isNonDefault()
    val indicator = if (sortActive) MarinerSpacing.lg else 0.dp
    val room = availableWidth - MarinerSpacing.minTouchTarget * 3 -
        MarinerSpacing.xs * 3 - indicator
    val required = with(LocalDensity.current) {
        listOf(filters, sort).map { label ->
            maxOf(
                MarinerSpacing.minTouchTarget,
                measurer.measure(label, style).size.width.toDp() + MarinerSpacing.sm * 2
            )
        }.reduce(Dp::plus)
    }
    val showIcons = room >= required + (MarinerSpacing.xl + MarinerSpacing.xs) * 2
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrowseRefreshButton(
            isRefreshing = isRefreshing,
            refreshDescription = refreshDescription,
            onRefresh = onRefresh
        )
        if (room >= required) {
            BrowseQueryAction(
                label = filters,
                description = filters,
                icon = MarinerIcon.Filter.takeIf { showIcons },
                active = count > 0,
                onClick = onOpenFilters,
                modifier = Modifier.testTag("browse-filter")
            )
            BrowseQueryAction(
                label = sort,
                description = sortSummary,
                icon = MarinerIcon.Sort.takeIf { showIcons && !sortActive },
                active = sortActive,
                showCheck = sortActive,
                onClick = onOpenSort,
                modifier = Modifier.testTag("browse-sort")
            )
        } else {
            BrowseFilterIconButton(appliedCount = count, onClick = onOpenFilters)
            BrowseSortIconButton(
                sortDescription = sortSummary,
                active = sortActive,
                onClick = onOpenSort
            )
        }
        BrowseLayoutToggle(
            layout = query.layout,
            onSelect = onLayoutChange
        )
    }
}

@Composable
private fun BrowseQueryAction(
    label: String,
    description: String,
    icon: MarinerIcon?,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCheck: Boolean = false
) {
    val color = if (active) MarinerPalette.PortLightForeground else MarinerPalette.OnSurface
    TextButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .widthIn(min = MarinerSpacing.minTouchTarget)
            .semantics {
                contentDescription = label
                stateDescription = description
            },
        contentPadding = PaddingValues(horizontal = MarinerSpacing.sm)
    ) {
        if (icon != null) {
            MarinerIconGlyph(
                icon = icon,
                modifier = Modifier.padding(end = MarinerSpacing.xs).size(MarinerSpacing.xl),
                tint = color
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = color
        )
        if (showCheck) {
            MarinerIconGlyph(
                icon = MarinerIcon.Check,
                modifier = Modifier.size(MarinerSpacing.lg),
                tint = color
            )
        }
    }
}

@Composable
private fun BrowseRefreshButton(
    isRefreshing: Boolean,
    refreshDescription: String,
    onRefresh: () -> Unit
) {
    MarinerIconButton(
        icon = MarinerIcon.Refresh,
        contentDescription = refreshDescription,
        onClick = onRefresh,
        enabled = !isRefreshing,
        tint = MarinerPalette.OnSurface,
        modifier = Modifier.testTag("browse-refresh")
    )
}
