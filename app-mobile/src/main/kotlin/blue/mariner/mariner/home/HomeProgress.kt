package blue.mariner.mariner.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Slim continuous progress height shared by the hero, cards and refresh bar. */
internal val HomeProgressHeight: Dp = MarinerSpacing.xs * 0.75f

private val RefreshTrackAlpha = 0.18f
private val RefreshSegmentFraction = 0.36f
private val RefreshAnimationMillis = 1_100

/** Continuous capsule progress line with no track gap or stop dot. */
@Composable
internal fun HomeProgressLine(
    progress: Float,
    contentDescription: String,
    modifier: Modifier = Modifier,
    trackColor: Color = MarinerPalette.OnSurface.copy(alpha = RefreshTrackAlpha),
    progressColor: Color = MarinerPalette.PortLight
) {
    val clamped = progress.coerceIn(0f, 1f)
    val description = contentDescription
    Box(
        modifier = modifier
            .height(HomeProgressHeight)
            .semantics {
                this.contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, cornerRadius = radius)
            val filledWidth = size.width * clamped
            if (filledWidth > 0f) {
                val drawnWidth = filledWidth
                    .coerceAtLeast(size.height)
                    .coerceAtMost(size.width)
                val left = if (layoutDirection == LayoutDirection.Rtl) {
                    size.width - drawnWidth
                } else {
                    0f
                }
                drawRoundRect(
                    color = progressColor,
                    topLeft = Offset(left, 0f),
                    size = Size(drawnWidth, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}

/** Slim indeterminate refresh line that snaps to a calm static state when motion is reduced. */
@Composable
internal fun HomeRefreshProgress(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.home_loadingAccessibility)
    val reducedMotion = MarinerMotion.LocalReducedMotion.current
    if (reducedMotion) {
        HomeStaticRefreshLine(label = label, modifier = modifier)
    } else {
        AnimatedRefreshLine(label = label, modifier = modifier)
    }
}

@Composable
private fun HomeStaticRefreshLine(label: String, modifier: Modifier) {
    val track = MarinerPalette.OnSurface.copy(alpha = RefreshTrackAlpha)
    val accent = MarinerPalette.PortLight
    Box(
        modifier = modifier
            .height(HomeProgressHeight)
            .semantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = track, cornerRadius = radius)
            val segmentWidth = size.width * RefreshSegmentFraction
            drawRoundRect(
                color = accent,
                size = Size(segmentWidth, size.height),
                topLeft = Offset((size.width - segmentWidth) / 2f, 0f),
                cornerRadius = radius
            )
        }
    }
}

@Composable
private fun AnimatedRefreshLine(label: String, modifier: Modifier) {
    val track = MarinerPalette.OnSurface.copy(alpha = RefreshTrackAlpha)
    val accent = MarinerPalette.PortLight
    val transition = rememberInfiniteTransition(label = "home-refresh")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = RefreshAnimationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "home-refresh-phase"
    )
    Box(
        modifier = modifier
            .height(HomeProgressHeight)
            .semantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = track, cornerRadius = radius)
            val segmentWidth = size.width * RefreshSegmentFraction
            val travel = (size.width - segmentWidth).coerceAtLeast(0f)
            val progress = if (layoutDirection == LayoutDirection.Rtl) {
                1f - phase
            } else {
                phase
            }
            drawRoundRect(
                color = accent,
                size = Size(segmentWidth, size.height),
                topLeft = Offset(travel * progress, 0f),
                cornerRadius = radius
            )
        }
    }
}
