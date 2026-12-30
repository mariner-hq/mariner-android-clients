package blue.mariner.mariner.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class MarinerPrimaryButtonContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var fontScale by mutableFloatStateOf(1f)

    @Before
    fun setUp() {
        fontScale = 1f
        MarinerThemeRuntime.reset()
    }

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `rendered primary button label meets contrast across themes and font scales`() {
        assertLabelContrast(useBrandAccent = false)
    }

    @Test
    fun `sign in accent label meets contrast across themes and font scales`() {
        assertLabelContrast(useBrandAccent = true)
    }

    private fun assertLabelContrast(useBrandAccent: Boolean) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = fontScale)
            ) {
                MarinerTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.SurfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        MarinerPrimaryButton(
                            text = "Skip",
                            onClick = {},
                            modifier = Modifier.testTag(PRIMARY_BUTTON_TAG),
                            useBrandAccent = useBrandAccent
                        )
                    }
                }
            }
        }

        for ((name, snapshot) in themeCases()) {
            applyTheme(snapshot)
            for (scale in listOf(1f, 2f)) {
                updateFontScale(scale)
                val buttonBounds = composeRule.onNodeWithTag(PRIMARY_BUTTON_TAG)
                    .fetchSemanticsNode()
                    .boundsInRoot
                val labelBounds = composeRule.onNodeWithText(
                    "Skip",
                    useUnmergedTree = true
                ).fetchSemanticsNode().boundsInRoot
                val pixels = composeRule.onRoot()
                    .captureToImage()
                    .toPixelMap()
                val background = dominantOpaqueColor(pixels, buttonBounds)
                var maxContrast = 0f
                var legiblePixels = 0
                pixels.forEachOpaquePixel(labelBounds) { pixel ->
                    if (pixel.toArgb() != background.toArgb()) {
                        val ratio = contrastRatio(pixel, background)
                        if (ratio > maxContrast) maxContrast = ratio
                        if (ratio >= MIN_CONTRAST) legiblePixels += 1
                    }
                }
                assertTrue(
                    "$name at ${(scale * 100).toInt()}% rendered label contrast " +
                        "max=$maxContrast background=${background.toArgbHex()}",
                    maxContrast >= MIN_CONTRAST
                )
                assertTrue(
                    "$name at ${(scale * 100).toInt()}% rendered label pixels=$legiblePixels",
                    legiblePixels >= 8
                )
            }
        }
    }

    private fun themeCases(): List<Pair<String, MarinerThemeSnapshot>> = listOf(
        "embedded-dark" to MarinerThemeSnapshot.MarinerDark,
        "embedded-light" to MarinerThemeSnapshot.MarinerLight,
        "custom-dark-low-contrast" to customTheme(
            id = "custom-dark-low-contrast",
            name = "Custom Dark Low Contrast",
            tokens = darkActionTokens
        ),
        "custom-light-low-contrast" to customTheme(
            id = "custom-light-low-contrast",
            name = "Custom Light Low Contrast",
            tokens = palePrimaryTokens
        ),
        "custom-all-alternatives-low" to customTheme(
            id = "custom-all-alternatives-low",
            name = "Custom All Alternatives Low",
            tokens = lowContrastDarkTokens
        ),
        "custom-mid-grey-primary" to customTheme(
            id = "custom-mid-grey-primary",
            name = "Custom Mid Grey Primary",
            tokens = midGreyTokens
        ),
        "custom-translucent-primary" to customTheme(
            id = "custom-translucent-primary",
            name = "Custom Translucent Primary",
            tokens = translucentPrimaryTokens
        )
    )

    private fun applyTheme(snapshot: MarinerThemeSnapshot) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(snapshot, cache = false)
        }
        composeRule.waitForIdle()
    }

    private fun updateFontScale(scale: Float) {
        composeRule.runOnUiThread { fontScale = scale }
        composeRule.waitForIdle()
    }

    private inline fun PixelMap.forEachOpaquePixel(
        bounds: Rect,
        inset: Int = 0,
        visit: (Color) -> Unit
    ) {
        val left = (bounds.left.toInt() + inset).coerceIn(0, width - 1)
        val top = (bounds.top.toInt() + inset).coerceIn(0, height - 1)
        // A label covers at least one pixel. An empty inset background must fail the probe.
        val minRight = if (inset == 0) left + 1 else 1
        val minBottom = if (inset == 0) top + 1 else 1
        val right = (bounds.right.toInt() - inset).coerceIn(minRight, width)
        val bottom = (bounds.bottom.toInt() - inset).coerceIn(minBottom, height)
        for (y in top until bottom) {
            for (x in left until right) {
                val color = this[x, y]
                if (color.alpha >= 0.99f) visit(color)
            }
        }
    }

    private fun dominantOpaqueColor(pixels: PixelMap, bounds: Rect): Color {
        val inset = (minOf(bounds.width, bounds.height) * 0.1f).toInt().coerceAtLeast(2)
        val counts = HashMap<Int, Int>()
        pixels.forEachOpaquePixel(bounds, inset) { color ->
            val argb = color.toArgb()
            counts[argb] = (counts[argb] ?: 0) + 1
        }
        val dominant = counts.maxByOrNull { it.value }?.key
            ?: error("Rendered primary button has no opaque pixels")
        return Color(dominant)
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + LUMINANCE_OFFSET) / (darker + LUMINANCE_OFFSET)
    }

    private fun Color.toArgbHex(): String = "#%08X".format(toArgb())

    private companion object {
        const val PRIMARY_BUTTON_TAG = "primary-button"
        const val MIN_CONTRAST = 4.5f
        const val LUMINANCE_OFFSET = 0.05f
    }
}
