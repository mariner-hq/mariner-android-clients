package blue.mariner.mariner.visual

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import org.junit.Assert.assertTrue

/** PixelCopy can return the uniform window background before the first native traversal. */
internal fun AndroidComposeTestRule<*, ComponentActivity>.awaitContentDraw() {
    waitUntil("Compose content drawn over the window background", 5_000) {
        runOnUiThread { activity.window.decorView.invalidate() }
        mainClock.advanceTimeByFrame()
        waitForIdle()
        distinctColors(onRoot().captureToImage().asAndroidBitmap()) > 1
    }
}

private fun Bitmap.writePreview(file: File) {
    file.parentFile?.mkdirs()
    assertTrue("$file must be populated", width > 0 && height > 0)
    file.outputStream().use {
        assertTrue("$file must encode", compress(Bitmap.CompressFormat.PNG, 100, it))
    }
    assertTrue("$file must exist", file.length() > 0L)
}

internal fun distinctColors(image: Bitmap): Int {
    val colors = HashSet<Int>()
    for (row in 0 until 18) {
        for (column in 0 until 12) {
            colors += image.getPixel(column * (image.width - 1) / 11, row * (image.height - 1) / 17)
        }
    }
    return colors.size
}

/** Artwork previews advance the Compose clock while the decoded frame is being painted. */
internal fun ComposeTestRule.captureArtwork(file: File, minDistinctColors: Int) {
    waitForIdle()
    fun frame(): Bitmap {
        mainClock.advanceTimeByFrame()
        waitForIdle()
        return onRoot().captureToImage().asAndroidBitmap()
    }
    var image = frame()
    var remaining = 10
    while (distinctColors(image) < minDistinctColors && remaining-- > 0) image = frame()
    image.writePreview(file)
    assertTrue("$file must contain rendered artwork", distinctColors(image) >= minDistinctColors)
}

/** Small labels and controls need full-pixel coverage, including variation in 8 of 9 tiles. */
internal fun ComposeTestRule.captureContent(file: File, minDistinctColors: Int): Bitmap {
    waitForIdle()
    val image = onRoot().captureToImage().asAndroidBitmap()
    image.writePreview(file)
    val colors = HashSet<Int>()
    val populated = BooleanArray(9)
    val first = arrayOfNulls<Int>(9)
    val row = IntArray(image.width)
    for (y in 0 until image.height) {
        image.getPixels(row, 0, image.width, 0, y, image.width, 1)
        val offset = (y * 3 / image.height) * 3
        for (x in row.indices) {
            val color = row[x]
            if (colors.size < minDistinctColors) colors += color
            val tile = offset + x * 3 / image.width
            if (first[tile] == null) first[tile] = color
            if (first[tile] != color) populated[tile] = true
        }
    }
    assertTrue("$file contains only ${colors.size} colors", colors.size >= minDistinctColors)
    val count = populated.count { it }
    assertTrue("$file populates only $count/9 regions", count >= 8)
    return image
}

internal fun assertRegionPopulated(image: Bitmap, bounds: Rect, label: String) {
    val left = floor(bounds.left).toInt().coerceIn(0, image.width)
    val top = floor(bounds.top).toInt().coerceIn(0, image.height)
    val right = ceil(bounds.right).toInt().coerceIn(0, image.width)
    val bottom = ceil(bounds.bottom).toInt().coerceIn(0, image.height)
    assertTrue("$label must have a visible capture region: $bounds", left < right && top < bottom)
    val first = image.getPixel(left, top)
    val row = IntArray(right - left)
    for (y in top until bottom) {
        image.getPixels(row, 0, row.size, left, y, row.size, 1)
        if (row.any { it != first }) return
    }
    org.junit.Assert.fail("$label must render more than one color in $bounds")
}
