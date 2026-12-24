package blue.mariner.mariner.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTvTypeTier
import blue.mariner.mariner.tv.components.TvHeroMediaColors

/**
 * Measured frame for the full-bleed Home canvas. In bleed mode the Home root
 * fills the viewport and applies the responsive five-percent safe frame plus
 * the compact rail width to chrome and shelves itself, while artwork extends
 * to every screen edge. Secondary routes keep the shell's padded frame.
 */
internal data class TvHomeCanvasInsets(
    val bleed: Boolean,
    val contentStart: Dp,
    val contentEnd: Dp,
    val top: Dp,
    val bottom: Dp
)

/**
 * Directional cinema scrim: protects the top chrome and start-side copy with
 * the resolved semantic media scrim, keeps the focal side vivid, and feathers
 * the artwork into the canvas background at the bottom with no hard seam.
 * Mirrors horizontally for RTL layouts.
 */
@Composable
internal fun TvHomeHeroScrim(isRtl: Boolean, media: TvHeroMediaColors) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to media.scrim.copy(alpha = 0.58f),
                        0.18f to media.scrim.copy(alpha = 0.24f),
                        0.38f to Color.Transparent,
                        0.54f to Color.Transparent,
                        0.68f to MarinerPalette.Background.copy(alpha = 0.18f),
                        0.82f to MarinerPalette.Background.copy(alpha = 0.56f),
                        0.93f to MarinerPalette.Background.copy(alpha = 0.88f),
                        1f to MarinerPalette.Background
                    )
                )
            )
    )
    // The start-side copy column can span up to 80% of a compact 16:9 frame
    // when the hero title wraps, so keep protection across the whole copy
    // column for legible text over bright or dark artwork while the focal end
    // stays vivid and full-bleed.
    val darkStops = listOf(
        0f to 0.92f,
        0.2f to 0.86f,
        0.4f to 0.82f,
        0.6f to 0.76f,
        0.8f to 0.62f,
        0.9f to 0.28f,
        1f to 0f
    )
    val stops = if (isRtl) {
        darkStops.map { (location, alpha) ->
            (1f - location) to media.scrim.copy(alpha = alpha)
        }.sortedBy { it.first }
    } else {
        darkStops.map { (location, alpha) ->
            location to media.scrim.copy(alpha = alpha)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(colorStops = stops.toTypedArray()))
    )
}

/**
 * One quiet local backdrop drawn behind hero chrome without changing its layout
 * bounds. The fill is fitted closely around the row and rounded into a single
 * capsule, which is a circle when only Refresh is present. That gives the
 * focused Port Light ring one adjacent dark surface at 3:1 or better and keeps
 * the Loading label readable over bright mountain or wave artwork without
 * stacking extra frames around the action.
 */
internal fun Modifier.tvHomeChromeBackdrop(color: Color): Modifier = drawBehind {
    val outset = MarinerSpacing.sm.toPx()
    val width = size.width + outset * 2f
    val height = size.height + outset * 2f
    val radius = height / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(-outset, -outset),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius, radius)
    )
}

/** Continuous compact progress treatment without Material dot or gap. */
@Composable
internal fun TvHomeProgressTimeline(
    fraction: Float,
    percentageLabel: String,
    minutesLabel: String?,
    typography: MarinerTvTypeTier,
    media: TvHeroMediaColors,
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    labelGap: Dp = MarinerSpacing.xs / 2
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Column(
        modifier = modifier.widthIn(max = maxWidth),
        verticalArrangement = Arrangement.spacedBy(labelGap)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(MarinerSpacing.xs)
                .clip(RoundedCornerShape(MarinerSpacing.xs / 2))
                .background(media.content.copy(alpha = 0.28f))
                .semantics {
                    contentDescription = percentageLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped)
                    .background(media.accent)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = percentageLabel,
                style = typography.heroProgress,
                color = media.accent,
                modifier = Modifier.weight(1f)
            )
            if (minutesLabel != null) {
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
                Text(
                    text = minutesLabel,
                    style = typography.heroProgress,
                    color = media.mutedContent,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}
