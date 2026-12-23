package blue.mariner.mariner.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarinerNavigationBar(
    selected: PrimaryDestination,
    onSelectTab: (PrimaryDestination) -> Unit,
    showFullLabels: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("primary-navigation-bottom"),
        color = MarinerPalette.SurfaceContainerLow,
        contentColor = MarinerPalette.OnSurfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                    )
                )
        ) {
            if (!showFullLabels) {
                Text(
                    text = selected.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.PortLight,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = MarinerSpacing.lg,
                            end = MarinerSpacing.lg,
                            top = MarinerSpacing.xs
                        )
                        .testTag("primary-navigation-selected-title")
                )
            }
            NavigationBar(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MarinerPalette.SurfaceContainerLow,
                contentColor = MarinerPalette.OnSurfaceVariant,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
                PrimaryDestination.entries.forEach { destination ->
                    MarinerBottomBarItem(
                        destination = destination,
                        selected = destination == selected,
                        onClick = { onSelectTab(destination) },
                        showFullLabel = showFullLabels
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.MarinerBottomBarItem(
    destination: PrimaryDestination,
    selected: Boolean,
    onClick: () -> Unit,
    showFullLabel: Boolean
) {
    val label = destination.label()
    val colors = NavigationBarItemDefaults.colors(
        selectedIconColor = MarinerPalette.PortLight,
        selectedTextColor = MarinerPalette.PortLight,
        indicatorColor = MarinerPalette.SurfaceContainerHigh,
        unselectedIconColor = MarinerPalette.OnSurfaceVariant,
        unselectedTextColor = MarinerPalette.OnSurfaceVariant,
        disabledIconColor = MarinerPalette.TextMuted,
        disabledTextColor = MarinerPalette.TextMuted
    )
    val icon: @Composable () -> Unit = {
        MarinerIconGlyph(
            icon = destination.icon(),
            modifier = Modifier,
            contentDescription = if (showFullLabel) null else label,
            tint = if (selected) {
                MarinerPalette.PortLight
            } else {
                MarinerPalette.OnSurfaceVariant
            }
        )
    }
    if (showFullLabel) {
        NavigationBarItem(
            selected = selected,
            onClick = onClick,
            modifier = Modifier.testTag("nav-tab-${destination.name}"),
            icon = icon,
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false
                )
            },
            colors = colors
        )
    } else {
        val rowScope = this
        Box(modifier = Modifier.weight(1f)) {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                    TooltipAnchorPosition.Above
                ),
                tooltip = {
                    PlainTooltip {
                        Text(text = label)
                    }
                },
                state = rememberTooltipState(),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowScope.NavigationBarItem(
                    selected = selected,
                    onClick = onClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nav-tab-${destination.name}"),
                    icon = icon,
                    label = null,
                    alwaysShowLabel = false,
                    colors = colors
                )
            }
        }
    }
}
