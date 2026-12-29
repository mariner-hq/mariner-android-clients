package blue.mariner.mariner.navigation

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.roundToInt

internal fun AndroidComposeTestRule<*, *>.setChrome(
    initial: PrimaryDestination = PrimaryDestination.Home,
    rtl: Boolean = false,
    fontScale: Float = 1f
) {
    setInteractiveShell(initial, rtl, fontScale)
    waitForIdle()
    runOnUiThread {
        activity.window.decorView.requestLayout()
        activity.window.decorView.invalidate()
    }
    waitForIdle()
    mainClock.advanceTimeByFrame()
    waitForIdle()
}

internal fun ComposeTestRule.captureRootBitmap(): Bitmap {
    waitForIdle()
    return onRoot().captureToImage().asAndroidBitmap()
}

internal fun dominantColorInTopBand(
    density: Float,
    bitmap: Bitmap,
    root: Rect,
    bounds: Rect
): Color {
    val scaleX = bitmap.width / root.width
    val scaleY = bitmap.height / root.height
    val inset = MarinerSpacing.lg.value * density
    val bandTop = 5f * density
    val bandBottom = 7f * density
    val left = ((bounds.left + inset - root.left) * scaleX).roundToInt()
        .coerceIn(0, bitmap.width - 1)
    val right = ((bounds.right - inset - root.left) * scaleX).roundToInt()
        .coerceIn(left + 1, bitmap.width)
    val top = ((bounds.top + bandTop - root.top) * scaleY).roundToInt()
        .coerceIn(0, bitmap.height - 1)
    val bottom = ((bounds.top + bandBottom - root.top) * scaleY).roundToInt()
        .coerceIn(top + 1, bitmap.height)
    val counts = HashMap<Int, Int>()
    for (y in top until bottom) {
        for (x in left until right) {
            val pixel = bitmap.getPixel(x, y)
            counts[pixel] = (counts[pixel] ?: 0) + 1
        }
    }
    val dominant = counts.maxByOrNull { it.value }?.key
        ?: error("navigation item has no rendered pixels")
    return Color(dominant)
}
