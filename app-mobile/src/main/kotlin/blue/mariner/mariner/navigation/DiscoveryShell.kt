package blue.mariner.mariner.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing

/** Whether the active destination owns the full screen without primary navigation. */
internal fun DiscoveryDestination.hidesPrimaryNavigation(): Boolean = when (this) {
    is DiscoveryDestination.Playback,
    is DiscoveryDestination.PartyLobby,
    is DiscoveryDestination.PartyLive -> true
    else -> false
}

private data class NavigationLabelMetrics(val maxWidth: Dp, val maxHeight: Dp)

/**
 * Phone and tablet shell that keeps native bottom navigation on compact
 * widths and swaps to a measured navigation rail at tablet widths. Compact
 * phones show full labels when every localized label fits on one line;
 * otherwise items stay icon-only with full semantic labels, the selected
 * destination title and long-press tooltips. The rail sizes itself from
 * measured labels so full labels never wrap mid-word or escape.
 */
@Composable
internal fun DiscoveryShell(
    state: DiscoveryNavigationState,
    onSelectTab: (PrimaryDestination) -> Unit,
    content: @Composable () -> Unit
) {
    val showNavigation = !state.current.hidesPrimaryNavigation()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val labels = PrimaryDestination.entries.map { destination -> destination.label() }
        val labelStyle = MaterialTheme.typography.labelMedium
        val textMeasurer = rememberTextMeasurer()
        val labelMetrics = remember(textMeasurer, labels, labelStyle, density) {
            val layouts = labels.map { label ->
                textMeasurer.measure(
                    text = AnnotatedString(label),
                    style = labelStyle,
                    softWrap = false,
                    maxLines = 1
                )
            }
            NavigationLabelMetrics(
                maxWidth = with(density) {
                    (layouts.maxOfOrNull { layout -> layout.size.width } ?: 0).toDp()
                },
                maxHeight = with(density) {
                    (layouts.maxOfOrNull { layout -> layout.size.height } ?: 0).toDp()
                }
            )
        }
        val destinationCount = PrimaryDestination.entries.size
        val bottomBarItemWidth = (
            (maxWidth - BottomBarHorizontalChromeTotal) / destinationCount
            ).coerceAtLeast(0.dp)
        val bottomLabelsFit = labelMetrics.maxWidth <= bottomBarItemWidth - MarinerSpacing.sm
        val useRail = maxWidth >= MarinerSpacing.navigationRailMinWidth
        if (useRail) {
            val safeTop = with(density) {
                WindowInsets.safeDrawing.getTop(this).toDp()
            }
            val safeBottom = with(density) {
                WindowInsets.safeDrawing.getBottom(this).toDp()
            }
            val availableRailHeight = (maxHeight - safeTop - safeBottom).coerceAtLeast(0.dp)
            val verticalItemHeight = maxOf(
                MarinerSpacing.minTouchTarget + MarinerSpacing.sm,
                RailIndicatorHeight + RailItemSpacing + labelMetrics.maxHeight
            )
            val verticalContentHeight = verticalItemHeight * destinationCount +
                RailItemSpacing * (destinationCount - 1) +
                RailVerticalPadding * 2
            val horizontalItemHeight = maxOf(
                MarinerSpacing.minTouchTarget,
                maxOf(RailIndicatorHeight, labelMetrics.maxHeight)
            )
            val horizontalContentHeight = horizontalItemHeight * destinationCount +
                RailItemSpacing * (destinationCount - 1) +
                RailVerticalPadding * 2
            val wideWindow = maxWidth >= MarinerSpacing.navigationRailMinWidth
            val horizontalRailItems = wideWindow &&
                verticalContentHeight > availableRailHeight &&
                horizontalContentHeight <= availableRailHeight
            val railWidth = if (horizontalRailItems) {
                maxOf(
                    MarinerSpacing.navigationRailWidth,
                    labelMetrics.maxWidth +
                        HorizontalRailIndicatorWidth +
                        MarinerSpacing.sm +
                        RailHorizontalPaddingTotal
                )
            } else {
                maxOf(
                    MarinerSpacing.navigationRailWidth,
                    labelMetrics.maxWidth + RailHorizontalPaddingTotal
                )
            }
            Row(modifier = Modifier.fillMaxSize()) {
                if (showNavigation) {
                    MarinerNavigationRail(
                        selected = state.selected,
                        onSelectTab = onSelectTab,
                        railWidth = railWidth,
                        horizontalItems = horizontalRailItems,
                        itemMinHeight = if (horizontalRailItems) {
                            horizontalItemHeight
                        } else {
                            verticalItemHeight
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    content()
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .then(
                            if (showNavigation) {
                                Modifier.consumeWindowInsets(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Bottom
                                    )
                                )
                            } else {
                                Modifier
                            }
                        )
                ) {
                    content()
                }
                if (showNavigation) {
                    MarinerNavigationBar(
                        selected = state.selected,
                        onSelectTab = onSelectTab,
                        showFullLabels = bottomLabelsFit
                    )
                }
            }
        }
    }
}
