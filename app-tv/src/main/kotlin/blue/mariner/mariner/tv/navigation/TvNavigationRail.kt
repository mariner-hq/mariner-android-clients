package blue.mariner.mariner.tv.navigation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R

/** Compact TV destination rail that overlays focus expansion without reflowing content. */
@Composable
internal fun TvNavigationRail(
    selected: TvPrimaryDestination,
    onSelect: (TvPrimaryDestination) -> Unit,
    focusRequesters: Map<TvPrimaryDestination, FocusRequester>,
    modifier: Modifier = Modifier,
    onFocusedItemChange: (TvPrimaryDestination?) -> Unit = {}
) {
    val reducedMotion = MarinerMotion.LocalReducedMotion.current
    var focusedItem by remember { mutableStateOf<TvPrimaryDestination?>(null) }
    val expanded = focusedItem != null
    val railWidth by animateDpAsState(
        targetValue = if (expanded) {
            MarinerSpacing.tvNavigationRailExpandedWidth
        } else {
            MarinerSpacing.tvNavigationRailWidth
        },
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = TV_RAIL_MOTION_MILLIS)
        },
        label = "tv-navigation-rail-width"
    )
    val navigationLabel = stringResource(R.string.tvShell_navigation)
    Surface(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .clipToBounds()
            .testTag(RAIL_TEST_TAG)
            .semantics { contentDescription = navigationLabel },
        color = MarinerPalette.SurfaceContainerLow,
        contentColor = MarinerPalette.OnSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = MarinerSpacing.xs, vertical = MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .width(compactContentWidth())
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .testTag(RAIL_BRAND_TEST_TAG),
                contentAlignment = Alignment.Center
            ) {
                PortLightMark(
                    modifier = Modifier.size(MarinerSpacing.minTouchTarget * 0.75f),
                    contentDescription = null
                )
            }
            TvPrimaryDestination.entries.forEach { destination ->
                TvNavigationRailItem(
                    destination = destination,
                    selected = destination == selected,
                    showLabel = expanded,
                    focusRequester = focusRequesters[destination],
                    onSelect = { onSelect(destination) },
                    onFocusChanged = { focused ->
                        if (focused) {
                            focusedItem = destination
                            onFocusedItemChange(destination)
                        } else if (focusedItem == destination) {
                            focusedItem = null
                            onFocusedItemChange(null)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TvNavigationRailItem(
    destination: TvPrimaryDestination,
    selected: Boolean,
    showLabel: Boolean,
    focusRequester: FocusRequester?,
    onSelect: () -> Unit,
    onFocusChanged: (Boolean) -> Unit
) {
    val label = destination.label()
    val interactionSource = remember { MutableInteractionSource() }
    var itemFocused by remember(destination) { mutableStateOf(false) }
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val containerColor = when {
        selected -> MarinerPalette.SurfaceContainerHigh
        itemFocused -> MarinerPalette.SurfaceContainer
        else -> MarinerPalette.SurfaceContainerLow
    }
    val focusBorder = if (itemFocused) {
        BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight)
    } else {
        null
    }
    val iconTint = when {
        itemFocused || selected -> MarinerPalette.PortLight
        else -> MarinerPalette.OnSurfaceVariant
    }
    val labelColor = if (selected) MarinerPalette.PortLight else MarinerPalette.OnSurface
    val alignModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }
    val borderModifier = if (focusBorder != null) {
        Modifier.border(focusBorder, shape)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(alignModifier)
            .testTag(railItemTag(destination))
            .heightIn(min = railItemMinHeight())
            .clip(shape)
            .background(containerColor, shape)
            .then(borderModifier)
            .onFocusChanged { state ->
                if (itemFocused != state.isFocused) {
                    itemFocused = state.isFocused
                    onFocusChanged(state.isFocused)
                }
            }
            .focusProperties { canFocus = true }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onSelect
            )
            .semantics(mergeDescendants = true) {
                this.selected = selected
            }
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = MarinerSpacing.sm)
                    .width(MarinerSpacing.xs / 2)
                    .heightIn(min = MarinerSpacing.xxl)
                    .testTag(railMarkerTag(destination))
                    .background(
                        color = MarinerPalette.PortLight,
                        shape = RoundedCornerShape(MarinerRadius.xs)
                    )
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = railItemMinHeight()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Box(
                modifier = Modifier
                    .width(compactContentWidth())
                    .heightIn(min = railItemMinHeight())
                    .testTag(railIconTag(destination)),
                contentAlignment = Alignment.Center
            ) {
                MarinerIconGlyph(
                    icon = destination.icon(),
                    modifier = Modifier.size(MarinerSpacing.xxl),
                    tint = iconTint,
                    contentDescription = if (showLabel) null else label
                )
            }
            if (showLabel) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = labelColor,
                    modifier = Modifier
                        .requiredWidth(expandedLabelWidth())
                        .padding(end = MarinerSpacing.md)
                )
            }
        }
    }
}

private fun compactContentWidth() = MarinerSpacing.tvNavigationRailWidth - MarinerSpacing.xs * 2

private fun expandedLabelWidth() =
    MarinerSpacing.tvNavigationRailExpandedWidth - MarinerSpacing.xs * 2 - compactContentWidth()

private fun railItemMinHeight() = MarinerSpacing.minTouchTarget + MarinerSpacing.sm

@Composable
private fun TvPrimaryDestination.label(): String = stringResource(
    when (this) {
        TvPrimaryDestination.Home -> R.string.tvShell_home
        TvPrimaryDestination.Search -> R.string.tvShell_search
        TvPrimaryDestination.Library -> R.string.tvShell_library
        TvPrimaryDestination.Account -> R.string.tvShell_account
    }
)

private fun TvPrimaryDestination.icon(): MarinerIcon = when (this) {
    TvPrimaryDestination.Home -> MarinerIcon.Home
    TvPrimaryDestination.Search -> MarinerIcon.Search
    TvPrimaryDestination.Library -> MarinerIcon.Library
    TvPrimaryDestination.Account -> MarinerIcon.Account
}

internal const val RAIL_TEST_TAG = "tv-navigation-rail"
internal const val RAIL_BRAND_TEST_TAG = "tv-navigation-rail-brand"
internal const val RAIL_SCRIM_TEST_TAG = "tv-navigation-rail-scrim"
internal const val TV_RAIL_MOTION_MILLIS = 160

internal fun railItemTag(destination: TvPrimaryDestination) = "tv-rail-${destination.name}"

internal fun railIconTag(destination: TvPrimaryDestination) = "tv-rail-icon-${destination.name}"

internal fun railMarkerTag(destination: TvPrimaryDestination) = "tv-rail-marker-${destination.name}"
