package blue.mariner.mariner.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

private val BottomBarOuterHorizontalInset: Dp = MarinerSpacing.lg
private val BottomBarOuterVerticalInset: Dp = MarinerSpacing.sm
private val BottomBarSurfaceHorizontalPadding: Dp = MarinerSpacing.sm
private val BottomBarSurfaceVerticalPadding: Dp = MarinerSpacing.sm
private val BottomBarIconSize: Dp = MarinerSpacing.xxl

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarinerNavigationBar(
    selected: PrimaryDestination,
    onSelectTab: (PrimaryDestination) -> Unit,
    labelWidths: List<Dp>
) {
    val tooltipPositionProvider = TooltipDefaults.rememberTooltipPositionProvider(
        TooltipAnchorPosition.Above,
        spacingBetweenTooltipAndAnchor = MarinerSpacing.sm
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(MarinerPalette.Background)
            .testTag("primary-navigation-bottom")
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .padding(vertical = BottomBarOuterVerticalInset)
    ) {
        // Reserve the translated width per tab before sharing surplus space. A single
        // long word (Downloads) should not cost the other four tabs their labels.
        val minimums = labelWidths.map {
            maxOf(MarinerSpacing.minTouchTarget, it + MarinerSpacing.sm)
        }
        val count = minimums.size
        val margin = ((maxWidth - MarinerSpacing.minTouchTarget * count) / 2).coerceAtLeast(0.dp)
        val padding = minOf(margin, BottomBarSurfaceHorizontalPadding)
        val inset = minOf(BottomBarOuterHorizontalInset, margin - padding)
        val available = maxWidth - (inset + padding) * 2
        val surplus = available - minimums.reduce { total, width -> total + width }
        val fullLabels = surplus >= 0.dp
        val equalSlots = !fullLabels || minimums.max() <= available / count
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = inset)
                .navigationChromeSurface(
                    if (fullLabels) {
                        MarinerNavigationChrome.BarSurfaceShape
                    } else {
                        MarinerNavigationChrome.RailSurfaceShape
                    }
                )
                .testTag("primary-navigation-surface")
                .padding(
                    horizontal = padding,
                    vertical = BottomBarSurfaceVerticalPadding
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrimaryDestination.entries.forEachIndexed { index, destination ->
                    MarinerBottomBarSlot(
                        destination = destination,
                        selected = destination == selected,
                        onClick = { onSelectTab(destination) },
                        showFullLabel = fullLabels,
                        weight = if (equalSlots) 1f else (minimums[index] + surplus / count).value,
                        tooltipPositionProvider = tooltipPositionProvider
                    )
                }
            }
            if (!fullLabels) {
                // Keep touch positions fixed. Center the caption under its glyph,
                // sliding inward at the edges so even long translations can wrap.
                val center = (selected.ordinal + 0.5f) / count
                Text(
                    text = selected.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerNavigationChrome.itemColors(selected = true).tint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val label = measurable.measure(constraints)
                            val width = constraints.maxWidth
                            val x = (width * center).toInt() - label.width / 2
                            layout(width, label.height) {
                                label.placeRelative(x.coerceIn(0, width - label.width), 0)
                            }
                        }
                        .testTag("primary-navigation-selected-title")
                )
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
    weight: Float,
    tooltipPositionProvider: PopupPositionProvider
) {
    val label = destination.label()
    Box(modifier = Modifier.weight(weight)) {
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
    val (tint, wash) = MarinerNavigationChrome.itemColors(selected)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .selectable(
                selected = selected,
                interactionSource = interactions,
                indication = null,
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
        // Clip the fill and press feedback together, leaving long captions their full width.
        Box(
            Modifier.matchParentSize()
                .clip(MarinerNavigationChrome.BarSurfaceShape)
                .background(wash)
                .indication(interactions, ripple())
        )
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
