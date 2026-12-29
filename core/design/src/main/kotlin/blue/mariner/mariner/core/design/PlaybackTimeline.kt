package blue.mariner.mariner.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection

/** Mirror the arrow for rewind, keeping the numeral upright. */
@Composable
fun PlaybackJumpGlyph(
    forward: Boolean,
    label: String?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier.size(MarinerSpacing.xxl + MarinerSpacing.sm),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_jump_ten),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.matchParentSize().graphicsLayer {
                scaleX = if (forward) 1f else -1f
            }
        )
        Icon(
            painterResource(R.drawable.ic_jump_value),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.matchParentSize()
        )
    }
}

@Composable
fun PlaybackSeekThumb(active: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(if (active) MarinerSpacing.xl else MarinerSpacing.lg)
            .background(playbackMediaColors().content, CircleShape)
    )
}

@Composable
fun PlaybackSeekTrack(fraction: Float, active: Boolean, modifier: Modifier = Modifier) {
    val accent = MarinerPalette.PortLight
    val rail = playbackMediaColors().content.copy(alpha = 0.38f)
    Canvas(
        modifier.fillMaxWidth().height(if (active) MarinerSpacing.sm else MarinerSpacing.xs)
    ) {
        val start = if (layoutDirection == LayoutDirection.Rtl) size.width else 0f
        val end = size.width - start
        val origin = Offset(start, center.y)
        drawLine(rail, origin, Offset(end, center.y), size.height, StrokeCap.Round)
        if (fraction > 0f) {
            val x = start + (end - start) * fraction.coerceAtMost(1f)
            drawLine(accent, origin, Offset(x, center.y), size.height, StrokeCap.Round)
        }
    }
}
