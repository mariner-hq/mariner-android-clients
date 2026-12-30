package blue.mariner.mariner.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTvTypeTier
import blue.mariner.mariner.tv.components.TV_HERO_ACCENT_SCRIM_ALPHA
import blue.mariner.mariner.tv.components.TV_HERO_TEXT_MIN_SCRIM_ALPHA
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
internal fun TvHomeHeroScrim(
    isRtl: Boolean,
    media: TvHeroMediaColors,
    start: Dp,
    copyWidth: () -> Int
) {
    val background = MarinerPalette.Background
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                // Follow the measured copy, leaving more of the picture clear
                // for short titles. Read at draw time, after text layout.
                val edge = ((start.toPx() + copyWidth()) / size.width).coerceIn(0.42f, 0.9f)
                val shade = Brush.horizontalGradient(
                    0f to media.scrim.copy(alpha = 0.98f),
                    edge * 0.75f to media.scrim.copy(alpha = TV_HERO_ACCENT_SCRIM_ALPHA),
                    edge to media.scrim.copy(alpha = TV_HERO_TEXT_MIN_SCRIM_ALPHA),
                    edge + (1f - edge) * 0.55f to media.scrim.copy(alpha = 0.08f),
                    1f to media.scrim.copy(alpha = 0f),
                    startX = if (isRtl) size.width else 0f,
                    endX = if (isRtl) 0f else size.width
                )
                onDrawBehind { drawRect(shade) }
            }
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to media.scrim.copy(alpha = 0.36f),
                        0.26f to Color.Transparent,
                        0.5f to Color.Transparent,
                        0.66f to background.copy(alpha = 0.22f),
                        0.81f to background.copy(alpha = 0.65f),
                        0.93f to background.copy(alpha = 0.92f),
                        1f to background
                    )
                )
            )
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
    trackWidth: Dp
) {
    val clamped = fraction.coerceIn(0f, 1f)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = percentageLabel,
            style = typography.heroProgress,
            color = media.mutedContent
        )
        Box(
            modifier = Modifier
                .width(trackWidth)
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
        if (minutesLabel != null) {
            Text(
                text = minutesLabel,
                style = typography.heroProgress,
                color = media.mutedContent
            )
        }
    }
}
