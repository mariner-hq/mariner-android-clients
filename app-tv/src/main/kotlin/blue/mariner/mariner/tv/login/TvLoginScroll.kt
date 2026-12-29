package blue.mariner.mariner.tv.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class TvLoginFieldBounds(val topPx: Float, val bottomPx: Float)

/**
 * Tracks focused login field bounds in scroll-content coordinates so keyboard
 * insets and content changes can keep the focused field fully visible without
 * forcing the scroll container past it.
 */
internal class TvLoginFieldGeometry(private val scrollOffsetPx: () -> Int) {
    private val boundsByField = mutableMapOf<TvLoginField, TvLoginFieldBounds>()
    private var viewportTopPx = 0f
    var version by mutableIntStateOf(0)
        private set

    fun onViewportPositioned(topPx: Float) {
        viewportTopPx = topPx
    }

    fun onFieldPositioned(field: TvLoginField, coordinates: LayoutCoordinates) {
        val top = coordinates.positionInRoot().y - viewportTopPx + scrollOffsetPx()
        val next = TvLoginFieldBounds(
            topPx = top,
            bottomPx = top + coordinates.size.height
        )
        val previous = boundsByField[field]
        if (
            previous == null ||
            abs(previous.topPx - next.topPx) > 0.5f ||
            abs(previous.bottomPx - next.bottomPx) > 0.5f
        ) {
            boundsByField[field] = next
            version += 1
        }
    }

    fun bounds(field: TvLoginField): TvLoginFieldBounds? = boundsByField[field]
}

internal object TvLoginScrollTarget {
    fun resolve(bounds: TvLoginFieldBounds, viewportPx: Int, marginPx: Int, maxValue: Int): Int {
        val safeViewport = viewportPx.coerceAtLeast(1)
        val safeMax = maxValue.coerceAtLeast(0)
        val fieldHeight = (bounds.bottomPx - bounds.topPx).coerceAtLeast(0f)
        val margin = minOf(
            marginPx.coerceAtLeast(0).toFloat(),
            ((safeViewport - fieldHeight) / 2f).coerceAtLeast(0f)
        )
        val marginLow = bounds.bottomPx + margin - safeViewport
        val marginHigh = bounds.topPx - margin
        val visibilityLow = bounds.bottomPx - safeViewport
        val visibilityHigh = bounds.topPx
        val hasMarginRange = marginLow <= marginHigh
        val hasVisibilityRange = visibilityLow <= visibilityHigh
        val low = when {
            hasMarginRange -> marginLow
            hasVisibilityRange -> visibilityLow
            else -> bounds.topPx
        }
        val high = when {
            hasMarginRange -> marginHigh
            hasVisibilityRange -> visibilityHigh
            else -> bounds.topPx
        }
        val clampedLow = low.coerceIn(0f, safeMax.toFloat())
        val clampedHigh = high.coerceIn(0f, safeMax.toFloat())
        val target = if (clampedLow <= clampedHigh) clampedHigh else clampedLow
        return target.roundToInt().coerceIn(0, safeMax)
    }
}
