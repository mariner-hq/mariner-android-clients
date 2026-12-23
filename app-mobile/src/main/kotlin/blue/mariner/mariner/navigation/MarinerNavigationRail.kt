package blue.mariner.mariner.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

internal val RailIndicatorHeight: Dp = MarinerSpacing.xxl + MarinerSpacing.sm
internal val VerticalRailIndicatorWidth: Dp = MarinerSpacing.minTouchTarget + MarinerSpacing.sm
internal val HorizontalRailIndicatorWidth: Dp = MarinerSpacing.xxl + MarinerSpacing.md
internal val RailItemSpacing: Dp = MarinerSpacing.xs
internal val RailVerticalPadding: Dp = MarinerSpacing.xs

@Composable
internal fun MarinerNavigationRail(
    selected: PrimaryDestination,
    onSelectTab: (PrimaryDestination) -> Unit,
    railWidth: Dp,
    horizontalItems: Boolean,
    itemMinHeight: Dp
) {
    Surface(
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .testTag("primary-navigation-rail"),
        color = MarinerPalette.SurfaceContainerLow,
        contentColor = MarinerPalette.OnSurfaceVariant
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)
                )
        ) {
            val viewportHeight = maxHeight
            val scrollState = rememberScrollState()
            val requesters = remember {
                PrimaryDestination.entries.associateWith { BringIntoViewRequester() }
            }
            LaunchedEffect(selected, viewportHeight) {
                withFrameNanos { }
                requesters[selected]?.bringIntoView()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(vertical = RailVerticalPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RailItemSpacing)
            ) {
                PrimaryDestination.entries.forEach { destination ->
                    val requester = requesters.getValue(destination)
                    MarinerRailItem(
                        destination = destination,
                        selected = destination == selected,
                        onClick = { onSelectTab(destination) },
                        horizontal = horizontalItems,
                        minHeight = itemMinHeight,
                        modifier = Modifier
                            .testTag("nav-tab-${destination.name}")
                            .bringIntoViewRequester(requester)
                    )
                }
            }
        }
    }
}

@Composable
private fun MarinerRailItem(
    destination: PrimaryDestination,
    selected: Boolean,
    onClick: () -> Unit,
    horizontal: Boolean,
    minHeight: Dp,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) MarinerPalette.PortLight else MarinerPalette.OnSurfaceVariant
    val indicatorWidth = if (horizontal) {
        HorizontalRailIndicatorWidth
    } else {
        VerticalRailIndicatorWidth
    }
    val icon: @Composable () -> Unit = {
        val indicatorModifier = Modifier
            .size(width = indicatorWidth, height = RailIndicatorHeight)
            .clip(RoundedCornerShape(MarinerRadius.large))
            .then(
                if (selected) {
                    Modifier.background(MarinerPalette.SurfaceContainerHigh)
                } else {
                    Modifier
                }
            )
        Box(
            modifier = indicatorModifier,
            contentAlignment = Alignment.Center
        ) {
            MarinerIconGlyph(
                icon = destination.icon(),
                modifier = Modifier.size(MarinerSpacing.xxl),
                tint = tint
            )
        }
    }
    val label: @Composable () -> Unit = {
        Text(
            text = destination.label(),
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
    }
    val itemModifier = modifier
        .fillMaxWidth()
        .heightIn(min = minHeight)
        .clip(RoundedCornerShape(MarinerRadius.medium))
        .selectable(
            selected = selected,
            onClick = onClick,
            role = Role.Tab
        )
        .semantics(mergeDescendants = true) {}
        .padding(horizontal = MarinerSpacing.xs)
    if (horizontal) {
        Row(
            modifier = itemModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                MarinerSpacing.sm,
                Alignment.CenterHorizontally
            )
        ) {
            icon()
            label()
        }
    } else {
        Column(
            modifier = itemModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                MarinerSpacing.xs,
                Alignment.CenterVertically
            )
        ) {
            icon()
            label()
        }
    }
}
