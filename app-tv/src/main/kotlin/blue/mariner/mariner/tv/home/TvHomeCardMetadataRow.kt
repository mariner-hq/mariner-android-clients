package blue.mariner.mariner.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.components.allocateMetadataWidths

@Composable
internal fun TvHomeCardMetadataRow(
    subtitle: String,
    metadata: String,
    prioritizeMetadata: Boolean,
    modifier: Modifier = Modifier
) {
    val style = if (prioritizeMetadata) {
        MaterialTheme.typography.bodyMedium
    } else {
        MaterialTheme.typography.labelMedium
    }
    val hasSubtitle = subtitle.isNotEmpty()
    val hasMetadata = metadata.isNotEmpty()
    val hasBoth = hasSubtitle && hasMetadata
    val separatorGap = MarinerSpacing.xs
    val separatorDot = MarinerSpacing.xs / 2
    Layout(
        modifier = modifier,
        content = {
            if (hasSubtitle) {
                TvHomeCardMetadataText(text = subtitle, style = style)
            }
            if (hasBoth) {
                Box(
                    modifier = Modifier
                        .size(separatorDot)
                        .background(
                            MarinerPalette.OnMedia.copy(alpha = 0.55f),
                            CircleShape
                        )
                )
            }
            if (hasMetadata) {
                TvHomeCardMetadataText(
                    text = metadata,
                    style = style,
                    maxLines = if (prioritizeMetadata) 2 else 1
                )
            }
        }
    ) { measurables, constraints ->
        val textMeasurables = if (hasBoth) {
            listOf(measurables.first(), measurables.last())
        } else {
            measurables
        }
        val separatorMeasurable = if (hasBoth) measurables[1] else null
        val separatorGapPx = separatorGap.roundToPx()
        val separatorDotPx = separatorDot.roundToPx().coerceAtLeast(1)
        val textGap = if (hasBoth) separatorGapPx * 2 + separatorDotPx else 0
        val naturalWidths = textMeasurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val maxWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            naturalWidths.sum() + textGap
        }
        val widths = allocateMetadataWidths(
            naturalWidths = naturalWidths,
            availableWidth = maxWidth,
            gap = textGap,
            prioritizedIndex = naturalWidths.lastIndex.takeIf { prioritizeMetadata && hasBoth }
        )
        val textPlaceables = textMeasurables.mapIndexed { index, measurable ->
            val width = widths[index].coerceAtLeast(0)
            if (width > 0) {
                measurable.measure(Constraints(maxWidth = width))
            } else {
                null
            }
        }
        val subtitlePlaceable = if (hasSubtitle) textPlaceables.first() else null
        val metadataPlaceable = if (hasMetadata) textPlaceables.last() else null
        val separatorPlaceable = separatorMeasurable
            ?.takeIf { subtitlePlaceable != null && metadataPlaceable != null }
            ?.measure(Constraints.fixed(separatorDotPx, separatorDotPx))
        val rowHeight = maxOf(
            textPlaceables.maxOfOrNull { it?.height ?: 0 } ?: 0,
            separatorPlaceable?.height ?: 0
        )
        layout(maxWidth, rowHeight) {
            var x = 0
            if (subtitlePlaceable != null) {
                subtitlePlaceable.placeRelative(
                    x,
                    ((rowHeight - subtitlePlaceable.height) / 2).coerceAtLeast(0)
                )
                x += subtitlePlaceable.width
            }
            if (separatorPlaceable != null) {
                x += separatorGapPx
                separatorPlaceable.placeRelative(
                    x,
                    ((rowHeight - separatorPlaceable.height) / 2).coerceAtLeast(0)
                )
                x += separatorPlaceable.width + separatorGapPx
            }
            if (metadataPlaceable != null) {
                metadataPlaceable.placeRelative(
                    x,
                    ((rowHeight - metadataPlaceable.height) / 2).coerceAtLeast(0)
                )
            }
        }
    }
}

@Composable
private fun TvHomeCardMetadataText(text: String, style: TextStyle, maxLines: Int = 1) {
    Text(
        text = text,
        style = style,
        color = MarinerPalette.OnMedia.copy(alpha = 0.88f),
        minLines = 1,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}
