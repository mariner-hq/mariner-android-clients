package blue.mariner.mariner.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

private val BottomBarOuterHorizontalInset: Dp = MarinerSpacing.lg
private val BottomBarOuterVerticalInset: Dp = MarinerSpacing.sm
private val BottomBarSurfaceHorizontalPadding: Dp = MarinerSpacing.sm
private val BottomBarSurfaceVerticalPadding: Dp = MarinerSpacing.sm
private val BottomBarIconOnlyItemMinHeight: Dp = MarinerSpacing.minTouchTarget
private val BottomBarFullLabelItemMinHeight: Dp = MarinerSpacing.minTouchTarget + MarinerSpacing.sm
private val BottomBarIconSize: Dp = MarinerSpacing.xxl

/** Horizontal chrome removed from the row before its five equal tab slots. */
internal val BottomBarHorizontalChromeTotal: Dp =
    (BottomBarOuterHorizontalInset + BottomBarSurfaceHorizontalPadding) * 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarinerNavigationBar(
    selected: PrimaryDestination,
    onSelectTab: (PrimaryDestination) -> Unit,
    showFullLabels: Boolean
) {
    val density = LocalDensity.current
    var selectedTitleHeight by remember { mutableStateOf(0.dp) }
    val tooltipPositionProvider = TooltipDefaults.rememberTooltipPositionProvider(
        TooltipAnchorPosition.Above,
        spacingBetweenTooltipAndAnchor = selectedTitleHeight + MarinerSpacing.sm
    )
    val background = MarinerPalette.Background
    val selectedTitleColor = MarinerPalette.accessibleContentFor(
        container = background,
        preferred = MarinerPalette.PortLight,
        backdrops = listOf(background)
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .testTag("primary-navigation-bottom")
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = BottomBarOuterHorizontalInset,
                    end = BottomBarOuterHorizontalInset,
                    top = BottomBarOuterVerticalInset,
                    bottom = BottomBarOuterVerticalInset
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!showFullLabels) {
                Text(
                    text = selected.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = selectedTitleColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { size ->
                            selectedTitleHeight = with(density) { size.height.toDp() }
                        }
                        .padding(
                            start = MarinerSpacing.lg,
                            end = MarinerSpacing.lg,
                            top = MarinerSpacing.xs / 2,
                            bottom = MarinerSpacing.xs / 2
                        )
                        .testTag("primary-navigation-selected-title")
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationChromeSurface()
                    .testTag("primary-navigation-surface")
                    .padding(
                        horizontal = BottomBarSurfaceHorizontalPadding,
                        vertical = BottomBarSurfaceVerticalPadding
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrimaryDestination.entries.forEach { destination ->
                        MarinerBottomBarSlot(
                            destination = destination,
                            selected = destination == selected,
                            onClick = { onSelectTab(destination) },
                            showFullLabel = showFullLabels,
                            tooltipPositionProvider = tooltipPositionProvider
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.MarinerBottomBarSlot(
    destination: PrimaryDestination,
    selected: Boolean,
    onClick: () -> Unit,
    showFullLabel: Boolean,
    tooltipPositionProvider: PopupPositionProvider
) {
    val label = destination.label()
    Box(modifier = Modifier.weight(1f)) {
        if (showFullLabel) {
            MarinerBottomBarItem(
                destination = destination,
                label = label,
                selected = selected,
                onClick = onClick,
                showFullLabel = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            TooltipBox(
                positionProvider = tooltipPositionProvider,
                tooltip = {
                    PlainTooltip {
                        Text(text = label)
                    }
                },
                state = rememberTooltipState(),
                modifier = Modifier.fillMaxWidth()
            ) {
                MarinerBottomBarItem(
                    destination = destination,
                    label = label,
                    selected = selected,
                    onClick = onClick,
                    showFullLabel = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun MarinerBottomBarItem(
    destination: PrimaryDestination,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    showFullLabel: Boolean,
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
        label = "bottom-navigation-selection-container"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) selectedTint else unselectedTint,
        animationSpec = animationSpec,
        label = "bottom-navigation-selection-tint"
    )
    val minimumHeight = if (showFullLabel) {
        BottomBarFullLabelItemMinHeight
    } else {
        BottomBarIconOnlyItemMinHeight
    }
    Box(
        modifier = modifier
            .heightIn(min = minimumHeight)
            .clip(MarinerNavigationChrome.SelectionShape)
            .background(container)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab
            )
            .semantics(mergeDescendants = true) {
                if (!showFullLabel) {
                    contentDescription = label
                }
            }
            .testTag("nav-tab-${destination.name}"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs / 2)
        ) {
            NavigationGlyph(
                destination = destination,
                selected = selected,
                tint = tint,
                modifier = Modifier.size(BottomBarIconSize)
            )
            if (showFullLabel) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = tint,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
