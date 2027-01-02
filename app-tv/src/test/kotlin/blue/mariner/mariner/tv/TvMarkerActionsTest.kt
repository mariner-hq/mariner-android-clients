package blue.mariner.mariner.tv

import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.tv.playback.TvMarkerState
import blue.mariner.mariner.tv.playback.TvPlaybackScreen
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvMarkerActionsTest {
    @get:Rule
    val rule = createComposeRule()

    private val intro = PlaybackMarker("intro", PlaybackMarkerKind.Intro, 0.0, 20.25)
    private val chapters = listOf(
        PlaybackMarker("1", PlaybackMarkerKind.Chapter, 0.0, title = "The Crossing"),
        PlaybackMarker("2", PlaybackMarkerKind.Chapter, 32.5)
    )
    private var markers by mutableStateOf(TvMarkerState(chapters, 0))
    private val seeks = mutableListOf<Long>()

    private fun player(rtl: Boolean = false) {
        rule.setContent {
            TvTestDirection(rtl) {
                MarinerTheme {
                    TvPlaybackScreen(
                        TvPlaybackUiState(
                            title = "The Last Crossing",
                            phase = TvPlaybackUiPhase.Ready,
                            positionMs = 8_000,
                            durationMs = 120_000,
                            markers = markers
                        ),
                        onClose = { error("Unexpected close") },
                        onRetry = {},
                        onReplay = {},
                        onTogglePlayPause = { error("Unexpected toggle") },
                        onSeek = { seeks += it }
                    )
                }
            }
        }
    }

    @Test
    fun `prompt arrival preserves intentional focus and focused expiry returns to play`() {
        player()
        rule.pressFocused(Key.DirectionRight)
        rule.runOnIdle { markers = markers.copy(skip = intro) }
        rule.onNodeWithContentDescription("Forward 10 seconds").assertIsFocused()
        rule.pressFocused(Key.DirectionUp)
        rule.pressFocused(Key.DirectionUp)
        rule.onNodeWithText("Skip intro").assertIsFocused()
        rule.onRoot().captureToImage().asAndroidBitmap()
            .writeTvPreview(File(tvPreviewDirectory("tv-playback-previews"), "skip.png"))
        rule.runOnIdle { markers = markers.copy(skip = null) }
        rule.onNodeWithContentDescription("Play media").assertIsFocused()
        rule.onNodeWithText("Skip intro").assertDoesNotExist()
        assertEquals(emptyList<Long>(), seeks)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `RTL chapters restore focus on Back and select exact chapter without following ticks`() {
        markers = markers.copy(skip = intro)
        player(rtl = true)
        rule.pressFocused(Key.DirectionUp)
        rule.pressFocused(Key.DirectionUp)
        rule.onNodeWithText("Skip intro").assertIsFocused()
        rule.pressFocused(Key.DirectionRight)
        val button = rule.onNodeWithText("Chapters").assertIsDisplayed().assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        rule.onNodeWithText("Current chapter: The Crossing", substring = true).assertIsFocused()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        rule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        button.assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        rule.onNode(isDialog()).captureToImage().asAndroidBitmap()
            .writeTvPreview(File(tvPreviewDirectory("tv-playback-previews"), "chapters-rtl.png"))
        rule.onNodeWithText("The Crossing", substring = true)
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.runOnIdle { markers = markers.copy(currentChapter = -1) }
        rule.onNodeWithText("Chapter 2 · 0:32").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        button.assertIsFocused()
        assertEquals(listOf(32_500L), seeks)
    }
}
