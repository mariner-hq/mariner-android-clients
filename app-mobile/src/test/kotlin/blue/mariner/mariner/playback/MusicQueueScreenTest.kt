package blue.mariner.mariner.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.MusicQueue
import blue.mariner.mariner.core.playback.MusicTrack
import blue.mariner.mariner.discovery.BrowseMusicQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class MusicQueueScreenTest : PlaybackScreenFixture() {
    @Test
    fun `natural completion advances one occurrence and the final one stays for replay`() {
        val tracks = List(3) { MusicTrack("1", "Song") }
        var queue by mutableStateOf(requireNotNull(MusicQueue.start(tracks, 1)))
        var ended by mutableStateOf(false)
        val advances = mutableListOf<Int>()
        composeRule.setContent {
            MarinerTheme {
                MusicQueueScreen(
                    queue = queue,
                    state = PlaybackUiState(
                        phase = if (ended) PlaybackUiPhase.Ended else PlaybackUiPhase.Ready,
                        advanceMusic = ended
                    ),
                    onBack = {},
                    onChange = { next, play -> if (play) advances.add(next.index) },
                    onSeek = {},
                    onPlayPause = {}
                )
            }
        }
        composeRule.runOnIdle { ended = true }
        composeRule.runOnIdle {
            assertEquals(listOf(2), advances)
            queue = requireNotNull(queue.next())
            ended = false
        }
        composeRule.runOnIdle { ended = true }
        composeRule.onNodeWithText(context.getString(R.string.playback_replay)).assertExists()
        composeRule.runOnIdle { assertEquals(listOf(2), advances) }
    }

    @Test
    fun `starts at chosen duplicate and bounded transport keeps paused intent`() {
        val tracks = List(2) { MusicTrack("1", "Song") }
        var queue by mutableStateOf<MusicQueue?>(null)
        var play = true
        composeRule.setContent {
            MarinerTheme {
                val current = queue
                if (current == null) {
                    BrowseMusicQueue(tracks) { queue = it }
                } else {
                    MusicQueueScreen(
                        queue = current,
                        state = PlaybackUiState(phase = PlaybackUiPhase.Ready),
                        onBack = {},
                        onChange = { next, playing ->
                            queue = next
                            play = playing
                        },
                        onSeek = {},
                        onPlayPause = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_musicQueue, 2)).performClick()
        val row = context.getString(R.string.browse_musicRow, 2, "Song")
        composeRule.onNodeWithText(row).performClick()
        val next = composeRule.onNodeWithText(context.getString(R.string.browse_musicNext))
        val previous = composeRule.onNodeWithText(context.getString(R.string.browse_musicPrevious))
        next.assertIsNotEnabled()
        previous.performScrollTo().performClick()
        previous.assertIsNotEnabled()
        assertFalse(play)
        assertEquals(0, queue?.index)
        next.performClick()
        next.assertIsNotEnabled()
        assertEquals(1, queue?.index)
    }
}
