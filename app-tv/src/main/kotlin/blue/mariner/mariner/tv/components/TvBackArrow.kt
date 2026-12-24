package blue.mariner.mariner.tv.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Quiet directional Back arrow mirrored for RTL layouts. */
@Composable
internal fun TvBackArrow(modifier: Modifier = Modifier, tint: Color = MarinerPalette.OnMedia) {
    val layoutDirection = LocalLayoutDirection.current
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
            color = tint,
            style = Stroke(
                width = MarinerSpacing.xs.toPx() / 2,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
