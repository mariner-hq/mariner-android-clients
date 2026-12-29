package blue.mariner.mariner.home

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.navigation.PreviewShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import blue.mariner.mariner.visual.distinctColors
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue

internal fun AndroidComposeTestRule<*, *>.setPreviewShell(
    fontScale: Float = 1f,
    rtl: Boolean = false,
    selected: PrimaryDestination = PrimaryDestination.Home,
    content: @Composable () -> Unit
) {
    setContent { PreviewShell(selected, fontScale, rtl, content) }
    applyInsets()
    waitForIdle()
}

internal fun AndroidComposeTestRule<*, *>.setHomePreview(
    state: HomeUiState,
    fontScale: Float = 1f,
    rtl: Boolean = false
) {
    setPreviewShell(fontScale, rtl) {
        HomeScreen(state = state, onRetry = {}, onRefresh = {})
    }
}

internal fun ComposeTestRule.capturePreview(
    name: String,
    minDistinctColors: Int = 12,
    expectedWidth: Int? = null,
    expectedHeight: Int? = null
): Bitmap {
    waitForIdle()
    mainClock.advanceTimeByFrame()
    waitForIdle()
    val image = onRoot().captureToImage().asAndroidBitmap()
    writeHomePreview(name, image)
    expectedWidth?.let { width ->
        assertTrue(
            "preview $name width ${image.width}",
            image.width == width
        )
    }
    expectedHeight?.let { height ->
        assertTrue(
            "preview $name height ${image.height}",
            image.height == height
        )
    }
    assertTrue(
        "preview $name must contain rendered artwork",
        distinctColors(image) >= minDistinctColors
    )
    return image
}

internal fun ComposeTestRule.captureTooltipPreview(text: String, name: String) {
    waitForIdle()
    mainClock.advanceTimeByFrame()
    waitForIdle()
    val image = onNodeWithText(text).captureToImage().asAndroidBitmap()
    writeHomePreview(name, image)
}

internal fun writeHomePreview(name: String, image: Bitmap) {
    val directory = File("build/outputs/home-previews").apply { mkdirs() }
    val file = File(directory, name)
    FileOutputStream(file).use { output ->
        assertTrue(
            "preview $name must encode",
            image.compress(Bitmap.CompressFormat.PNG, 100, output)
        )
    }
    assertTrue("preview $name must be populated", image.width > 0 && image.height > 0)
    assertTrue("preview $name must exist", file.length() > 0L)
}

internal fun writeHomeMeasurements(name: String, values: Map<String, Any?>) {
    val directory = File("build/outputs/home-previews").apply { mkdirs() }
    val body = values.entries.joinToString(",\n") { (key, value) ->
        "  \"$key\": ${encode(value)}"
    }
    File(directory, name).writeText("{\n$body\n}\n")
}

private fun encode(value: Any?): String = when (value) {
    null -> "null"
    is String -> "\"${value.replace("\"", "\\\"")}\""
    is Number, is Boolean -> value.toString()
    is List<*> -> value.joinToString(prefix = "[", postfix = "]") { encode(it) }
    is Map<*, *> -> value.entries.joinToString(prefix = "{", postfix = "}") { (key, item) ->
        "\"$key\": ${encode(item)}"
    }
    else -> "\"$value\""
}
