package blue.mariner.mariner.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection

/**
 * Inset-safe back control for artwork stages. The scrimmed circular surface
 * keeps the arrow readable over bright or busy artwork while the touch target
 * stays at least [MarinerSpacing.minTouchTarget].
 */
@Composable
fun MarinerOverlayBackButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val layoutDirection = LocalLayoutDirection.current
    Box(
        modifier = modifier
            .size(MarinerSpacing.minTouchTarget)
            .clip(CircleShape)
            .background(MarinerPalette.OverlayScrim)
            .border(
                width = MarinerSpacing.xs / 2,
                color = MarinerPalette.OnMedia.copy(alpha = 0.22f),
                shape = CircleShape
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        MarinerBackArrowGlyph(
            layoutDirection = layoutDirection,
            color = MarinerPalette.OnMedia,
            modifier = Modifier.size(MarinerSpacing.xxl)
        )
    }
}

/** Shared mirrored back arrow used by top bars and artwork overlays. */
@Composable
internal fun MarinerBackArrowGlyph(
    layoutDirection: LayoutDirection,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val width = size.width
        val height = size.height
        val tipX = if (isRtl) width * 0.8f else width * 0.2f
        val armX = if (isRtl) width * 0.56f else width * 0.44f
        val shaftEndX = if (isRtl) width * 0.2f else width * 0.8f
        val arrowPath = Path().apply {
            moveTo(armX, height * 0.25f)
            lineTo(tipX, height * 0.5f)
            lineTo(armX, height * 0.75f)
            moveTo(tipX, height * 0.5f)
            lineTo(shaftEndX, height * 0.5f)
        }
        drawPath(
            path = arrowPath,
            color = color,
            style = Stroke(
                width = MarinerSpacing.xs.toPx() / 2,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
