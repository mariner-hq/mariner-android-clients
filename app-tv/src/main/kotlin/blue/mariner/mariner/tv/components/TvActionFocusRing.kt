package blue.mariner.mariner.tv.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.max
import kotlin.math.min

/**
 * Focus ring geometry shared by TV action controls. The ring occupies the
 * full existing four-dp edge band: a two-and-a-half-dp high-contrast ring
 * around a one-and-a-half-dp separating inset, so the action never changes
 * bounds, padding or content position on focus.
 */
internal val TV_ACTION_FOCUS_TOTAL_WIDTH = MarinerSpacing.xs
internal val TV_ACTION_FOCUS_SEPARATOR_WIDTH = MarinerSpacing.xs * 0.375f
internal val TV_ACTION_FOCUS_RING_WIDTH =
    TV_ACTION_FOCUS_TOTAL_WIDTH - TV_ACTION_FOCUS_SEPARATOR_WIDTH

/**
 * Draws one unmistakable two-band focus ring inside [shape] without changing
 * layout geometry. [ringColor] is light on dark themes and dark on light
 * themes; [separatorColor] is the opposite scheme token so the ring stays
 * distinct from the action fill.
 */
internal fun Modifier.tvActionFocusRing(
    focused: Boolean,
    shape: Shape,
    ringColor: Color,
    separatorColor: Color
): Modifier = drawWithContent {
    drawContent()
    if (!focused) return@drawWithContent
    val ringWidth = TV_ACTION_FOCUS_RING_WIDTH.toPx()
    val separatorWidth = TV_ACTION_FOCUS_SEPARATOR_WIDTH.toPx()
    drawFocusBand(
        shape = shape,
        color = ringColor,
        inset = 0f,
        width = ringWidth
    )
    drawFocusBand(
        shape = shape,
        color = separatorColor,
        inset = ringWidth,
        width = separatorWidth
    )
}

private fun DrawScope.drawFocusBand(shape: Shape, color: Color, inset: Float, width: Float) {
    if (width <= 0f) return
    val half = width / 2f
    val offset = inset + half
    val stroke = Stroke(width = width)
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> {
            val rect = outline.roundRect
            val widthPx = rect.width - offset * 2f
            val heightPx = rect.height - offset * 2f
            if (widthPx <= 0f || heightPx <= 0f) return
            val outerRadius = min(
                min(rect.topLeftCornerRadius.x, rect.topRightCornerRadius.x),
                min(rect.bottomRightCornerRadius.x, rect.bottomLeftCornerRadius.x)
            )
            val radius = max(0f, outerRadius - offset)
            drawRoundRect(
                color = color,
                topLeft = Offset(rect.left + offset, rect.top + offset),
                size = Size(widthPx, heightPx),
                cornerRadius = CornerRadius(radius, radius),
                style = stroke
            )
        }
        is Outline.Rectangle -> {
            val rect = outline.rect
            val widthPx = rect.width - offset * 2f
            val heightPx = rect.height - offset * 2f
            if (widthPx <= 0f || heightPx <= 0f) return
            drawRect(
                color = color,
                topLeft = Offset(rect.left + offset, rect.top + offset),
                size = Size(widthPx, heightPx),
                style = stroke
            )
        }
        is Outline.Generic -> {
            if (inset != 0f) return
            clipPath(outline.path) {
                drawPath(
                    path = outline.path,
                    color = color,
                    style = Stroke(width = width * 2f)
                )
            }
        }
    }
}
