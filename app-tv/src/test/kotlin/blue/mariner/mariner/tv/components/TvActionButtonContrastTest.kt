package blue.mariner.mariner.tv.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvActionButtonContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `primary action renders the shared resolved pair for failing themes`() {
        val cases = listOf(
            customTheme(
                id = "tv-mid-grey",
                primary = "#777777",
                alternative = "#7a7a7a"
            ) to Color(0xFF777777),
            customTheme(
                id = "tv-translucent",
                primary = "rgba(128, 128, 128, 0.5)",
                alternative = "rgba(128, 128, 128, 0.5)"
            ) to Color.White
        )
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TvActionButton(text = "Continue", onClick = {}, primary = true)
                }
            }
        }
        for ((snapshot, expectedContainer) in cases) {
            composeRule.runOnUiThread {
                MarinerThemeRuntime.apply(snapshot, cache = false)
            }
            composeRule.waitForIdle()
            assertEquals(expectedContainer, MarinerPalette.PrimaryActionContainer)
            val pixels = composeRule.onNodeWithText("Continue")
                .captureToImage()
                .toPixelMap()
            val counts = HashMap<Int, Int>()
            for (y in 0 until pixels.height) {
                for (x in 0 until pixels.width) {
                    val pixel = pixels[x, y]
                    if (pixel.alpha < 0.99f) continue
                    val argb = pixel.toArgb()
                    counts[argb] = (counts[argb] ?: 0) + 1
                }
            }
            val dominant = counts.maxByOrNull { it.value }?.key
                ?: error("Rendered TV action has no opaque pixels")
            val background = Color(dominant)
            assertEquals(expectedContainer, background)
            var maxContrast = 0f
            for (y in 0 until pixels.height) {
                for (x in 0 until pixels.width) {
                    val pixel = pixels[x, y]
                    if (pixel.alpha < 0.99f) continue
                    if (pixel.toArgb() == dominant) continue
                    val ratio = contrastRatio(pixel, background)
                    if (ratio > maxContrast) maxContrast = ratio
                }
            }
            assertTrue(
                "${snapshot.id} TV label contrast max=$maxContrast",
                maxContrast >= MIN_CONTRAST
            )
        }
    }

    private fun customTheme(
        id: String,
        primary: String,
        alternative: String
    ): MarinerThemeSnapshot {
        val tokens = buildMap {
            put("color-scheme", "dark")
            put("primary", primary)
            for (token in ALTERNATIVE_TOKENS) put(token, alternative)
        }
        return MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens))
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + LUMINANCE_OFFSET) / (darker + LUMINANCE_OFFSET)
    }

    private companion object {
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
