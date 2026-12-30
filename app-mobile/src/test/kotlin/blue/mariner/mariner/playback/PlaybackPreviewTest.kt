package blue.mariner.mariner.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackPreviewTest : PlaybackControlsFixture() {
    private val extras = PlaybackExtrasUi(
        available = true,
        offSubtitleSelected = false,
        subtitles = PlaybackSubtitlesUi.Loaded(
            listOf(
                PlaybackSubtitleOptionUi(
                    "en",
                    "English",
                    "en",
                    "VTT",
                    servable = true,
                    selected = true
                ),
                PlaybackSubtitleOptionUi("fr", "Français", "fr", "VTT", servable = true)
            )
        ),
        currentChapterIndex = 1,
        chapters = PlaybackChaptersUi.Loaded(
            listOf(
                PlaybackChapterUi("1", "Departure", 0L),
                PlaybackChapterUi("2", "The northern passage", 1_800_000L)
            ),
            PlaybackMarkerAnalysisState.Completed,
            false
        )
    )

    @Test
    fun `portrait controls and settings`() = showControls("portrait")

    @Test
    @Config(qualifiers = "ar-w320dp-h568dp", fontScale = 2f)
    fun `narrow translated controls and settings`() = showControls("large")

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `landscape controls and settings`() = showControls("compact")

    private fun showControls(name: String) {
        val controls = controls()
        val photo = File(
            System.getProperty("user.home"),
            ".local/state/mariner-android-rc/validation/visual-reference"
        ).listFiles().orEmpty().filter { it.extension == "jpg" }.minByOrNull { it.name }
            ?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
        setPlaybackContent {
            PlaybackScreenContent(
                state = playingVideo.copy(
                    title = "The Last Crossing",
                    positionMs = 2_753_000L,
                    durationMs = 6_551_000L,
                    extras = extras
                ),
                callbacks = playbackCallbacks,
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = {
                    if (photo != null) Image(photo, null, it, contentScale = ContentScale.Fit)
                }
            )
        }
        val pause = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        )
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val previous = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        )
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(!pause.overlaps(previous))
        capture(name)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText("English")
            .performScrollTo().assertIsDisplayed().assertIsSelected()
        capture("$name-settings", sheet = true)
        composeRule.onNodeWithText("The northern passage")
            .performScrollTo().assertIsDisplayed().assertIsSelected()
        capture("$name-chapters", sheet = true)
    }

    @Test
    fun `next episode includes the countdown and play action`() {
        val controls = controls()
        val next = PlaybackNextUpUi("next", "Landfall", runtimeMinutes = 44, episodeNumber = 3)
        setPlaybackContent {
            Player(
                controls,
                playingVideo.copy(
                    phase = PlaybackUiPhase.Ended,
                    isPlaying = false,
                    extras = extras.copy(nextUp = next, nextUpRemainingSeconds = 8)
                )
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpCountdown, 8))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpPlay))
            .assertIsDisplayed()
        capture("next")
    }

    private fun capture(name: String, sheet: Boolean = false) {
        val node = if (sheet) {
            composeRule.onNodeWithTag("playback-settings-sheet")
        } else {
            composeRule.onRoot()
        }
        val bitmap = node.captureToImage().asAndroidBitmap()
        val folder = File("build/outputs/playback-previews").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
