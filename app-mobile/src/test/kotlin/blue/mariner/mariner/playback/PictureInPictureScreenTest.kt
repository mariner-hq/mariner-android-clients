package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
internal class PictureInPictureScreenTest : PlaybackScreenFixture() {
    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `explicit entry keeps one video and captions while hiding controls until expansion`() {
        var pinned by mutableStateOf(false)
        var playing by mutableStateOf(false)
        var surfaces = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        itemId = "one",
                        phase = PlaybackUiPhase.Ready,
                        isPlaying = playing,
                        extras = PlaybackExtrasUi(subtitleOverlayText = "Caption")
                    ),
                    onClose = {},
                    onMinimize = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {},
                    inPictureInPicture = pinned,
                    onPictureInPicture = { pinned = true },
                    playerSurface = {
                        remember { ++surfaces }
                        Box(it.testTag("video"))
                    }
                )
            }
        }
        description(R.string.playback_pip).assertDoesNotExist()
        composeRule.runOnIdle { playing = true }
        description(R.string.playback_pip).clickTouchTarget()
        description(R.string.playback_minimize).assertDoesNotExist()
        description(R.string.playback_close).assertDoesNotExist()
        composeRule.onNodeWithTag("video").assertIsDisplayed()
        composeRule.onNodeWithText("Caption").assertIsDisplayed()
        composeRule.runOnIdle { pinned = false }
        description(R.string.playback_close).assertIsDisplayed()
        assertEquals(1, surfaces)
    }
}
