package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import kotlin.math.abs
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
@Config(qualifiers = "w640dp-h360dp")
class PlaybackChromeScrimTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var virtualNowMs = 0L

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    private fun controls(): PlaybackControlsVisibility =
        PlaybackControlsVisibility(clockMs = { virtualNowMs })

    private fun readyState(
        isPlaying: Boolean = false,
        extras: PlaybackExtrasUi = PlaybackExtrasUi()
    ) = PlaybackUiState(
        itemId = "item-1",
        title = "Arrival",
        phase = PlaybackUiPhase.Ready,
        positionMs = 30_000L,
        durationMs = 120_000L,
        isPlaying = isPlaying,
        mode = PlaybackMode.Direct,
        reason = PlaybackReason.DirectSupported,
        extras = extras
    )

    private fun callbacks() = PlaybackScreenCallbacks(
        onClose = {},
        onRetry = {},
        onTogglePlayPause = {},
        onSeek = {},
        onReplay = {},
        onResumeFromPrompt = {},
        onRestartFromPrompt = {},
        onDismissNextUp = {},
        onSelectSubtitle = {},
        onReloadSubtitles = {},
        onSkipMarker = {},
        onPreviousChapter = {},
        onNextChapter = {},
        onSeekChapter = {},
        onPreviewTrickplay = {},
        onClearTrickplayPreview = {},
        onManageSubtitles = {},
        onPlayNext = { _, _ -> }
    )

    private fun setPlaybackContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            MarinerTheme {
                content()
            }
        }
    }

    @Test
    fun `rendered landscape scrims fade smoothly while keeping content support opaque enough`() {
        var media: PlaybackMediaColors? = null
        setPlaybackContent {
            val colors = playbackMediaColors()
            SideEffect { media = colors }
            PlaybackScreenContent(
                state = readyState(
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = PlaybackChaptersUi.Loaded(
                            chapters = listOf(
                                PlaybackChapterUi("c1", "Opening", 0L),
                                PlaybackChapterUi("c2", "Finale", 60_000L)
                            ),
                            analysis = PlaybackMarkerAnalysisState.Completed,
                            analysisPending = false
                        )
                    )
                ),
                callbacks = callbacks(),
                controls = controls(),
                touchExplorationEnabled = false,
                playerSurface = { modifier ->
                    Box(modifier.background(Color.White))
                }
            )
        }
        composeRule.waitForIdle()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val colors = checkNotNull(media)
        val height = pixels.height
        val width = pixels.width
        val x = 1.coerceAtMost(width - 1)

        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot
        assertScrimSupport(
            label = "top chrome",
            alpha = scrimAlpha(pixels[x, close.center.y.toInt()]),
            media = colors
        )
        assertScrimSupport(
            label = "bottom chrome",
            alpha = scrimAlpha(pixels[x, play.center.y.toInt()]),
            media = colors
        )

        val topMaxJump = maxAdjacentAlphaJump(
            pixels = pixels,
            x = x,
            startY = 0,
            endY = (height * 0.45f).toInt().coerceAtLeast(2)
        )
        val bottomMaxJump = maxAdjacentAlphaJump(
            pixels = pixels,
            x = x,
            startY = (height * 0.5f).toInt(),
            endY = height - 1
        )
        assertTrue(
            "top scrim transition jump $topMaxJump should be soft",
            topMaxJump < MAX_SOFT_SCRIM_STEP
        )
        assertTrue(
            "bottom scrim transition jump $bottomMaxJump should be soft",
            bottomMaxJump < MAX_SOFT_SCRIM_STEP
        )
        assertTrue(
            "top outer edge should remain dark",
            scrimAlpha(pixels[x, 0]) >= MIN_OUTER_EDGE_ALPHA
        )
        assertTrue(
            "bottom outer edge should remain dark",
            scrimAlpha(pixels[x, height - 1]) >= MIN_OUTER_EDGE_ALPHA
        )
    }

    @Test
    fun `hidden controls keep the player frame transparent in landscape`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(isPlaying = true),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier ->
                    Box(modifier.background(Color.White))
                }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        virtualNowMs += PlaybackControlsVisibility.DEFAULT_IDLE_TIMEOUT_MS
        composeRule.runOnIdle { controls.onIdleTimeout() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        assertEquals(
            Color.White.toArgb(),
            pixels[1, 1].toArgb()
        )
        assertEquals(
            Color.White.toArgb(),
            pixels[1, pixels.height - 2].toArgb()
        )
    }

    private fun assertScrimSupport(label: String, alpha: Float, media: PlaybackMediaColors) {
        assertTrue(
            "$label rendered scrim alpha $alpha should stay at least " +
                PLAYBACK_CHROME_MIN_SCRIM_ALPHA,
            alpha >= PLAYBACK_CHROME_MIN_SCRIM_ALPHA - SCRIM_ALPHA_TOLERANCE
        )
        for (frame in listOf(Color.White, Color.Black)) {
            val scrim = media.scrim.copy(alpha = alpha).compositeOver(frame)
            val content = media.content.compositeOver(scrim)
            assertTrue(
                "$label content contrast over $frame",
                contrastRatio(content, scrim) >= 4.5f
            )
            val muted = media.mutedContent.compositeOver(scrim)
            assertTrue(
                "$label muted contrast over $frame",
                contrastRatio(muted, scrim) >= 4.5f
            )
        }
    }

    private fun maxAdjacentAlphaJump(
        pixels: androidx.compose.ui.graphics.PixelMap,
        x: Int,
        startY: Int,
        endY: Int
    ): Float {
        var previous = scrimAlpha(pixels[x, startY])
        var maxJump = 0f
        for (y in (startY + 1)..endY) {
            val current = scrimAlpha(pixels[x, y])
            val jump = abs(current - previous)
            if (jump > maxJump) maxJump = jump
            previous = current
        }
        return maxJump
    }

    private fun scrimAlpha(pixel: Color): Float = (1f - pixel.red).coerceIn(0f, 1f)

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + LUMINANCE_OFFSET) / (darker + LUMINANCE_OFFSET)
    }

    private companion object {
        const val MAX_SOFT_SCRIM_STEP = 0.2f
        const val MIN_OUTER_EDGE_ALPHA = 0.8f
        const val SCRIM_ALPHA_TOLERANCE = 0.04f
        const val LUMINANCE_OFFSET = 0.05f
    }
}
