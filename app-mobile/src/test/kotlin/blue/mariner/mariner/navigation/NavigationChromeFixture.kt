package blue.mariner.mariner.navigation

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.core.design.MarinerPalette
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

/** Sample just outside the icon, within the full-strength part of the selection. */
internal fun navigationItemBackground(
    density: Float,
    bitmap: Bitmap,
    root: Rect,
    bounds: Rect
): Color {
    val scaleX = bitmap.width / root.width
    val scaleY = bitmap.height / root.height
    val x = ((bounds.center.x - 12f * density - root.left) * scaleX).roundToInt()
    val y = ((bounds.center.y - root.top) * scaleY).roundToInt()
    return Color(bitmap.getPixel(x, y))
}

internal fun navigationTone(depth: Float, selected: Boolean = false): Color {
    val surface = MarinerPalette.OnSurface.copy(alpha = 0.08f * (1f - depth))
        .compositeOver(MarinerPalette.SurfaceContainer)
    if (!selected) return surface
    return MarinerPalette.PortLight.copy(alpha = 0.12f).compositeOver(surface)
}
