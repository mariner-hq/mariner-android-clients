package blue.mariner.mariner.tv

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import kotlin.math.abs
import org.junit.Assert.assertEquals

internal fun contrastRatio(first: Color, second: Color): Float =
    contrastRatio(first.luminance(), second.luminance())

internal fun contrastRatio(first: Float, second: Float): Float =
    (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)

internal data class SafeCrop(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal fun fivePercentSafeCrop(root: DpRect): SafeCrop {
    val insetX = (root.right.value - root.left.value) * 0.05f
    val insetY = (root.bottom.value - root.top.value) * 0.05f
    return SafeCrop(
        left = root.left.value + insetX,
        top = root.top.value + insetY,
        right = root.right.value - insetX,
        bottom = root.bottom.value - insetY
    )
}

internal fun ComposeTestRule.textLayoutOf(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    onNodeWithText(text, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { layout ->
            layout(results)
        }
    assertEquals("expected one text layout for '$text'", 1, results.size)
    return results.single()
}

internal fun ComposeTestRule.applyTheme(snapshot: MarinerThemeSnapshot) {
    runOnUiThread {
        MarinerThemeRuntime.apply(snapshot, cache = false)
    }
    waitForIdle()
}

internal fun portLightPixelCount(node: SemanticsNodeInteraction, tolerance: Float = 0.03f): Int =
    palettePixelCount(node, MarinerPalette.PortLight, tolerance)

internal fun focusRingPixelCount(node: SemanticsNodeInteraction): Int =
    palettePixelCount(node, MarinerPalette.FocusRing)

private fun palettePixelCount(
    node: SemanticsNodeInteraction,
    expected: Color,
    tolerance: Float = 0.03f
): Int {
    val pixels = node.captureToImage().toPixelMap()
    var count = 0
    for (y in 0 until pixels.height) {
        for (x in 0 until pixels.width) {
            val color = pixels[x, y]
            if (
                abs(color.red - expected.red) < tolerance &&
                abs(color.green - expected.green) < tolerance &&
                abs(color.blue - expected.blue) < tolerance
            ) {
                count += 1
            }
        }
    }
    return count
}
