package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/** One secondary detail action with its localized accessibility label. */
internal data class DetailActionSpec(
    val text: String,
    val contentDescription: String,
    val icon: MarinerIcon,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val busy: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Adaptive secondary action grid shared by detail screens. Actions are quiet,
 * icon-led tonal tiles grouped in balanced rows: the last partial row expands
 * evenly instead of leaving a stranded cell. Large text collapses to full-width
 * rows so every label wraps completely without overflow.
 */
@Composable
internal fun DetailActionGrid(
    actions: List<DetailActionSpec>,
    columns: Int,
    modifier: Modifier = Modifier
) {
    if (actions.isEmpty()) return
    val safeColumns = columns.coerceAtLeast(1)
    val stacked = safeColumns == 1
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("item-detail-actions"),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        actions.chunked(safeColumns).forEach { rowActions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                val cellWeight = safeColumns.toFloat() / rowActions.size
                rowActions.forEach { action ->
                    DetailActionCell(
                        action = action,
                        stacked = stacked,
                        modifier = Modifier.weight(cellWeight)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailActionCell(
    action: DetailActionSpec,
    stacked: Boolean,
    modifier: Modifier = Modifier
) {
    val contentColor = if (action.enabled) {
        MarinerPalette.TextFoam
    } else {
        MarinerPalette.TextMuted
    }
    val containerColor = if (action.enabled) {
        MarinerPalette.SurfaceContainerLow
    } else {
        MarinerPalette.SurfaceContainerLowest
    }
    val glyphContainerColor = if (action.enabled) {
        MarinerPalette.SurfaceContainerHigh
    } else {
        MarinerPalette.SurfaceContainerLow
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .clip(RoundedCornerShape(MarinerRadius.medium))
                .background(containerColor)
                .clickable(
                    enabled = action.enabled,
                    role = Role.Button,
                    onClick = action.onClick
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = action.contentDescription
                }
                .padding(
                    horizontal = MarinerSpacing.sm,
                    vertical = MarinerSpacing.sm
                ),
            contentAlignment = if (stacked) Alignment.CenterStart else Alignment.Center
        ) {
            if (stacked) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    DetailActionGlyph(
                        action = action,
                        containerColor = glyphContainerColor,
                        contentColor = contentColor
                    )
                    Text(
                        text = action.text,
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    DetailActionGlyph(
                        action = action,
                        containerColor = glyphContainerColor,
                        contentColor = contentColor
                    )
                    Text(
                        text = action.text,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        action.errorMessage?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.Error,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                }
            )
        }
    }
}

@Composable
private fun DetailActionGlyph(
    action: DetailActionSpec,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .size(MarinerSpacing.xxl + MarinerSpacing.sm)
            .clip(RoundedCornerShape(MarinerRadius.small))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        if (action.busy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(MarinerSpacing.xl)
                    .clearAndSetSemantics {},
                color = contentColor,
                strokeWidth = MarinerSpacing.xs / 2
            )
        } else {
            MarinerIconGlyph(
                icon = action.icon,
                modifier = Modifier.size(MarinerSpacing.xl),
                tint = contentColor
            )
        }
    }
}
