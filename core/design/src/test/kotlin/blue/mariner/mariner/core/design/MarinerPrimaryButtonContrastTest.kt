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
import blue.mariner.mariner.core.api.ResolvedTheme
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
                            modifier = Modifier.testTag(PRIMARY_BUTTON_TAG)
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
                val inset = (minOf(buttonBounds.width, buttonBounds.height) * 0.1f)
                    .toInt()
                    .coerceAtLeast(2)
                val background = dominantOpaqueColor(
                    pixels = pixels,
                    left = (buttonBounds.left.toInt() + inset).coerceIn(0, pixels.width - 1),
                    top = (buttonBounds.top.toInt() + inset).coerceIn(0, pixels.height - 1),
                    right = (buttonBounds.right.toInt() - inset).coerceIn(1, pixels.width),
                    bottom = (buttonBounds.bottom.toInt() - inset).coerceIn(1, pixels.height)
                )
                val left = labelBounds.left.toInt().coerceIn(0, pixels.width - 1)
                val top = labelBounds.top.toInt().coerceIn(0, pixels.height - 1)
                val right = labelBounds.right.toInt().coerceIn(left + 1, pixels.width)
                val bottom = labelBounds.bottom.toInt().coerceIn(top + 1, pixels.height)
                var maxContrast = 0f
                var legiblePixels = 0
                for (y in top until bottom) {
                    for (x in left until right) {
                        val pixel = pixels[x, y]
                        if (pixel.alpha < 0.99f) continue
                        if (pixel.toArgb() == background.toArgb()) continue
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
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b1622",
                "on-primary" to "#ffffff"
            )
        ),
        "custom-light-low-contrast" to customTheme(
            id = "custom-light-low-contrast",
            name = "Custom Light Low Contrast",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "#f8fafc",
                "primary" to "#f8fafc",
                "on-primary" to "#ffffff"
            )
        ),
        "custom-all-alternatives-low" to customTheme(
            id = "custom-all-alternatives-low",
            name = "Custom All Alternatives Low",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "#c0c6da",
                alternative = "#b6bccb"
            )
        ),
        "custom-mid-grey-primary" to customTheme(
            id = "custom-mid-grey-primary",
            name = "Custom Mid Grey Primary",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "#777777",
                alternative = "#7a7a7a"
            )
        ),
        "custom-translucent-primary" to customTheme(
            id = "custom-translucent-primary",
            name = "Custom Translucent Primary",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "rgba(128, 128, 128, 0.5)",
                alternative = "rgba(128, 128, 128, 0.5)"
            )
        )
    )

    private fun lowContrastAlternatives(
        scheme: String,
        primary: String,
        alternative: String
    ): Map<String, String> = buildMap {
        put("color-scheme", scheme)
        put("primary", primary)
        for (token in ALTERNATIVE_TOKENS) put(token, alternative)
    }

    private fun customTheme(
        id: String,
        name: String,
        tokens: Map<String, String>
    ): MarinerThemeSnapshot = MarinerThemeSnapshot.from(
        ResolvedTheme(id = id, name = name, tokens = tokens)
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

    private fun dominantOpaqueColor(
        pixels: PixelMap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): Color {
        val counts = HashMap<Int, Int>()
        for (y in top until bottom) {
            for (x in left until right) {
                val color = pixels[x, y]
                if (color.alpha < 0.99f) continue
                val argb = color.toArgb()
                counts[argb] = (counts[argb] ?: 0) + 1
            }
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
        val ALTERNATIVE_TOKENS = listOf(
            "on-primary",
            "primary-foreground",
            "on-primary-fixed",
            "on-primary-fixed-variant",
            "on-primary-container",
            "on-surface",
            "on-background",
            "text-foam",
            "on-surface-variant",
            "muted-foreground",
            "on-secondary",
            "on-tertiary",
            "inverse-on-surface"
        )
    }
}
