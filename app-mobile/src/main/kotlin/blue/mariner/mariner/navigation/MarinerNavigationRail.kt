package blue.mariner.mariner.navigation

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

internal val RailIndicatorHeight: Dp = MarinerSpacing.xxl
internal val HorizontalRailIndicatorWidth: Dp = MarinerSpacing.xxl
internal val RailItemSpacing: Dp = MarinerSpacing.xs
internal val RailOuterMargin: Dp = MarinerSpacing.xs
internal val RailSurfacePadding: Dp = MarinerSpacing.xs / 2
internal val RailItemHorizontalPadding: Dp = MarinerSpacing.xs
internal val RailVerticalPadding: Dp = RailOuterMargin + RailSurfacePadding
internal val RailHorizontalPaddingTotal: Dp =
    (RailOuterMargin + RailSurfacePadding + RailItemHorizontalPadding) * 2

@Composable
internal fun MarinerNavigationRail(
    selected: PrimaryDestination,
    onSelectTab: (PrimaryDestination) -> Unit,
    railWidth: Dp,
    horizontalItems: Boolean,
    itemMinHeight: Dp
) {
    Box(
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(MarinerPalette.Background)
            .testTag("primary-navigation-rail"),
        contentAlignment = Alignment.TopCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)
                )
                .padding(vertical = RailOuterMargin)
                .padding(horizontal = RailOuterMargin)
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationChromeSurface(MarinerNavigationChrome.RailSurfaceShape)
                    .testTag("primary-navigation-rail-surface")
                    .padding(
                        horizontal = RailSurfacePadding,
                        vertical = RailSurfacePadding
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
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
    val reducedMotion = MarinerMotion.LocalReducedMotion.current
    val animationSpec = remember(reducedMotion) {
        MarinerNavigationChrome.selectionAnimationSpec(reducedMotion)
    }
    val selectedContainer = MarinerNavigationChrome.selectionContainerColor()
    val selectedTint = MarinerNavigationChrome.selectedContentColor()
    val unselectedTint = MarinerNavigationChrome.unselectedContentColor()
    val container by animateColorAsState(
        targetValue = if (selected) selectedContainer else Color.Transparent,
        animationSpec = animationSpec,
        label = "rail-navigation-selection-container"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) selectedTint else unselectedTint,
        animationSpec = animationSpec,
        label = "rail-navigation-selection-tint"
    )
    val icon: @Composable () -> Unit = {
        NavigationGlyph(
            destination = destination,
            selected = selected,
            tint = tint,
            modifier = Modifier.size(MarinerSpacing.xxl)
        )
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
        .clip(MarinerNavigationChrome.SelectionShape)
        .background(container)
        .selectable(
            selected = selected,
            onClick = onClick,
            role = Role.Tab
        )
        .semantics(mergeDescendants = true) {}
        .padding(horizontal = RailItemHorizontalPadding)
    Box(
        modifier = itemModifier,
        contentAlignment = Alignment.Center
    ) {
        if (horizontal) {
            Row(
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
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    RailItemSpacing,
                    Alignment.CenterVertically
                )
            ) {
                icon()
                label()
            }
        }
    }
}
