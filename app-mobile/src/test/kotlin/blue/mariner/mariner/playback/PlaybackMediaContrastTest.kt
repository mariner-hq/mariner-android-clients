package blue.mariner.mariner.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.design.PLAYBACK_CHROME_MIN_SCRIM_ALPHA
import blue.mariner.mariner.core.design.PlaybackMediaColors
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class PlaybackMediaContrastTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var renderedMedia: PlaybackMediaColors? = null
    private var frame by mutableStateOf(Color.White)

    @Before
    fun setUp() {
        renderedMedia = null
        frame = Color.White
        MarinerThemeRuntime.reset()
    }

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `custom light scrim and dark or transparent foreground use semantic fallback`() {
        val fallbackScrim = requireNotNull(
            MarinerThemeSnapshot.MarinerDark.color("overlay-scrim")
        )
        val fallbackContent = requireNotNull(
            MarinerThemeSnapshot.MarinerDark.color("on-media")
        )
        val cases = listOf(
            "light scrim and dark foreground" to mapOf(
                "color-scheme" to "light",
                "overlay-scrim" to "#ffffff",
                "on-media" to "#000000"
            ),
            "translucent light scrim and transparent foreground" to mapOf(
                "color-scheme" to "dark",
                "overlay-scrim" to "rgba(255, 255, 255, 0.85)",
                "on-media" to "rgba(0, 0, 0, 0)"
            ),
            "default scrim and transparent foreground" to mapOf(
                "color-scheme" to "light",
                "on-media" to "rgba(0, 0, 0, 0)"
            ),
            "default scrim and dark foreground" to mapOf(
                "color-scheme" to "dark",
                "on-media" to "#111111"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                val media = playbackMediaColors()
                SideEffect { renderedMedia = media }
            }
        }
        for ((name, tokens) in cases) {
            applyTheme("case-${name.hashCode()}", tokens)
            val media = checkNotNull(renderedMedia) { "No media colors for $name" }
            val expectsCustomScrimFallback = tokens.containsKey("overlay-scrim")
            if (expectsCustomScrimFallback) {
                assertEquals("$name scrim", fallbackScrim, media.scrim)
            }
            assertEquals("$name content", fallbackContent, media.content)
            assertEquals("$name muted", fallbackContent.copy(alpha = 0.88f), media.mutedContent)
            assertEquals("$name backdrop alpha", 1f, media.backdrop.alpha)
            assertTrue("$name backdrop dark", media.backdrop.luminance() < 0.05f)
            assertTrue("$name scrim dark", media.scrim.luminance() < 0.05f)
            assertCompositedContrast(name, media)
        }
    }

    @Test
    fun `rendered subtitles stay dark and legible over white and black frames`() {
        val cases = listOf(
            "light scrim and dark foreground" to mapOf(
                "color-scheme" to "light",
                "overlay-scrim" to "#ffffff",
                "on-media" to "#000000"
            ),
            "translucent light scrim and transparent foreground" to mapOf(
                "color-scheme" to "dark",
                "overlay-scrim" to "rgba(255, 255, 255, 0.85)",
                "on-media" to "rgba(0, 0, 0, 0)"
            ),
            "dark foreground with default scrim" to mapOf(
                "color-scheme" to "dark",
                "on-media" to "#101010"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                val media = playbackMediaColors()
                SideEffect { renderedMedia = media }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(frame)
                ) {
                    PlaybackSubtitleOverlay(
                        text = "Contrast caption",
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        for ((name, tokens) in cases) {
            applyTheme("render-${name.hashCode()}", tokens)
            val media = checkNotNull(renderedMedia) { "No media colors for $name" }
            for (frameColor in listOf(Color.White, Color.Black)) {
                composeRule.runOnUiThread { frame = frameColor }
                composeRule.waitForIdle()
                val bitmap = renderContent()
                assertTrue("$name frame rendered", bitmap.width > 0 && bitmap.height > 0)
                assertEquals(
                    "$name frame ${frameColor.toArgb()}",
                    frameColor.toArgb(),
                    bitmap.getPixel(bitmap.width / 2, bitmap.height / 4)
                )
                assertRenderedSubtitleContrast(
                    label = "$name over ${if (frameColor == Color.White) "white" else "black"}",
                    bitmap = bitmap,
                    frame = frameColor,
                    media = media
                )
            }
        }
    }

    @Test
    fun `rendered play pause control keeps high contrast over a pale frame`() {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White)
                ) {
                    PlaybackControls(
                        state = PlaybackUiState(
                            itemId = "item-1",
                            title = "Arrival",
                            phase = PlaybackUiPhase.Ready,
                            positionMs = 30_000L,
                            durationMs = 120_000L,
                            isPlaying = true,
                            mode = PlaybackMode.Direct,
                            reason = PlaybackReason.DirectSupported
                        ),
                        scrubFraction = null,
                        onScrubStart = {},
                        onScrubChange = {},
                        onScrubCommit = {},
                        onScrubCancel = {},
                        onTogglePlayPause = {},
                        onSeek = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val pause = composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.playback_pauseDescription)
        ).fetchSemanticsNode().boundsInRoot
        val bitmap = renderContent()
        val insetX = (pause.width * 0.2f).toInt()
        val insetY = (pause.height * 0.2f).toInt()
        val left = (pause.left.toInt() + insetX).coerceAtLeast(0)
        val top = (pause.top.toInt() + insetY).coerceAtLeast(0)
        val right = (pause.right.toInt() - insetX).coerceAtMost(bitmap.width - 1)
        val bottom = (pause.bottom.toInt() - insetY).coerceAtMost(bitmap.height - 1)
        assertTrue(
            "pause control bounds $pause must have a scannable interior",
            right > left && bottom > top
        )
        var minLuminance = 1f
        var maxLuminance = 0f
        for (y in top..bottom) {
            for (x in left..right) {
                val luminance = Color(bitmap.getPixel(x, y)).luminance()
                if (luminance < minLuminance) minLuminance = luminance
                if (luminance > maxLuminance) maxLuminance = luminance
            }
        }
        assertTrue(
            "play pause backing must stay dark over pale video: min=$minLuminance",
            minLuminance < 0.08f
        )
        assertTrue(
            "play pause icon must stay bright over its backing: max=$maxLuminance",
            maxLuminance > 0.7f
        )
        val ratio = (maxLuminance + 0.05f) / (minLuminance + 0.05f)
        assertTrue(
            "play pause rendered contrast must be at least 4.5:1, was $ratio",
            ratio >= 4.5f
        )
    }

    private fun applyTheme(id: String, tokens: Map<String, String>) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(
                MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens)),
                cache = false
            )
        }
        composeRule.waitForIdle()
    }

    private fun assertCompositedContrast(label: String, media: PlaybackMediaColors) {
        for (frameColor in listOf(Color.White, Color.Black)) {
            for (alpha in listOf(0.78f, PLAYBACK_CHROME_MIN_SCRIM_ALPHA)) {
                val chromeScrim = composite(media.scrim.copy(alpha = alpha), frameColor)
                val chromeContent = composite(media.content, chromeScrim)
                val chromeMuted = composite(media.mutedContent, chromeScrim)
                assertTrue(
                    "$label chrome content contrast at alpha=$alpha over $frameColor",
                    contrastRatio(chromeContent, chromeScrim) >= 4.5f
                )
                assertTrue(
                    "$label chrome muted contrast at alpha=$alpha over $frameColor",
                    contrastRatio(chromeMuted, chromeScrim) >= 4.5f
                )
            }
            val subtitleScrim = composite(media.scrim.copy(alpha = 0.86f), frameColor)
            assertTrue(
                "$label subtitle scrim dark over $frameColor",
                subtitleScrim.luminance() < 0.05f
            )
            assertTrue(
                "$label subtitle contrast over $frameColor",
                contrastRatio(composite(media.content, subtitleScrim), subtitleScrim) >= 4.5f
            )
        }
    }

    private fun renderContent(): Bitmap {
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val content = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            assertNotNull("Activity content missing", content)
            val view = content.getChildAt(0)
            assertTrue("Compose view must be laid out", view.width > 0 && view.height > 0)
            val rendered = Bitmap.createBitmap(
                view.width,
                view.height,
                Bitmap.Config.ARGB_8888
            )
            view.draw(Canvas(rendered))
            bitmap = rendered
        }
        return requireNotNull(bitmap)
    }

    private fun assertRenderedSubtitleContrast(
        label: String,
        bitmap: Bitmap,
        frame: Color,
        media: PlaybackMediaColors
    ) {
        val frameArgb = frame.toArgb()
        val expectedBackground = composite(media.scrim.copy(alpha = 0.86f), frame)
        val backgroundArgb = expectedBackground.toArgb()
        assertTrue(
            "$label subtitle surface must stay dark: ${Integer.toHexString(backgroundArgb)}",
            expectedBackground.luminance() < 0.05f
        )
        val width = bitmap.width
        val height = bitmap.height
        val startY = height / 2
        var surfacePixels = 0
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in startY until height) {
            for (x in 0 until width) {
                if (bitmap.getPixel(x, y) == backgroundArgb) {
                    surfacePixels += 1
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        assertTrue(
            "$label subtitle surface rendered pixels=$surfacePixels",
            surfacePixels > 100
        )
        val backgroundMatchesFrame = backgroundArgb == frameArgb
        val density = composeRule.activity.resources.displayMetrics.density
        val insetX = (10f * density).toInt().coerceAtLeast(1)
        val insetY = (8f * density).toInt().coerceAtLeast(1)
        val scanMinX = if (backgroundMatchesFrame) 0 else minX + insetX
        val scanMaxX = if (backgroundMatchesFrame) width - 1 else maxX - insetX
        val scanMinY = if (backgroundMatchesFrame) startY else minY + insetY
        val scanMaxY = if (backgroundMatchesFrame) height - 1 else maxY - insetY
        assertTrue(
            "$label subtitle bounds",
            scanMaxX > scanMinX && scanMaxY > scanMinY
        )
        var maxContrast = 0f
        var legiblePixels = 0
        for (y in scanMinY..scanMaxY) {
            for (x in scanMinX..scanMaxX) {
                val pixel = bitmap.getPixel(x, y)
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), expectedBackground)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= 4.5f) legiblePixels += 1
            }
        }
        assertTrue(
            "$label rendered subtitle contrast max=$maxContrast pixels=$legiblePixels",
            maxContrast >= 4.5f
        )
        assertTrue(
            "$label rendered subtitle content pixels=$legiblePixels",
            legiblePixels >= 10
        )
        assertTrue(
            "$label resolved content should be light",
            media.content.luminance() > 0.7f
        )
    }

    private fun composite(foreground: Color, background: Color): Color {
        val alpha = foreground.alpha
        return Color(
            red = foreground.red * alpha + background.red * (1f - alpha),
            green = foreground.green * alpha + background.green * (1f - alpha),
            blue = foreground.blue * alpha + background.blue * (1f - alpha),
            alpha = 1f
        )
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
