package blue.mariner.mariner.core.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

@Composable
fun PlaybackStatusCard(
    message: String,
    loadingDescription: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val media = playbackMediaColors()
    val accent = MarinerPalette.PortLight
    val backing = media.scrim.copy(alpha = 0.8f)
    val diameter = if (compact) {
        MarinerSpacing.minTouchTarget + MarinerSpacing.lg
    } else {
        MarinerSpacing.minTouchTarget *
            2 +
            MarinerSpacing.sm
    }
    val angle = if (MarinerMotion.LocalReducedMotion.current) {
        null
    } else {
        rememberInfiniteTransition(label = "bearing").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1350, easing = LinearEasing)),
            label = "orbit"
        )
    }
    Column(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Box(
            modifier = Modifier.background(backing, CircleShape).padding(diameter * 0.15f)
                .semantics { contentDescription = loadingDescription },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(diameter)) {
                val stroke = Stroke(width = size.width * 0.045f, cap = StrokeCap.Round)
                drawCircle(accent.copy(alpha = 0.24f), style = stroke)
                rotate(angle?.value ?: 180f) {
                    drawArc(accent, 0f, 112f, false, style = stroke)
                    rotate(130f) {
                        drawCircle(accent, size.width * 0.038f, Offset(size.width, center.y))
                    }
                }
            }
            PortLightMark(Modifier.size(diameter * 0.53f))
        }
        Text(
            text = message,
            modifier = Modifier.background(backing, CircleShape)
                .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.xs),
            style = MaterialTheme.typography.labelMedium,
            color = media.content,
            textAlign = TextAlign.Center
        )
    }
}
