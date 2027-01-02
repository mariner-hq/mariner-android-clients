package blue.mariner.mariner.playback

import androidx.activity.ComponentDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.NativeSetting
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackSettingsNavigationTest : PlaybackControlsFixture() {
    @Test
    fun `audio and speed change inside settings without transport actions`() {
        val controls = controls()
        val audio = NativeOption(
            NativeSetting.Audio,
            false,
            2,
            "fr",
            "Director",
            serverAudioIndex = 17,
            commentary = true
        )
        val speed = NativeOption(NativeSetting.Speed, false, speed = 1.5f)
        val changes = mutableListOf<NativeOption>()
        setPlaybackContent {
            PlaybackScreenContent(
                state = playingVideo.copy(nativeOptions = listOf(audio, speed)),
                callbacks = playbackCallbacks.copy(onNativeOption = { changes.add(it) }),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText("Commentary", substring = true).performScrollTo().performClick()
        composeRule.onNodeWithText("1.5×").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(listOf(audio, speed), changes) }
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `compact landscape fills dark surface and settings sheet stays reachable`() {
        val controls = controls()
        var closes = 0
        setPlaybackContent {
            PlaybackScreenContent(
                state = playingVideo.copy(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = PlaybackChaptersUi.Loaded(
                            chapters = listOf(PlaybackChapterUi("c1", "One", 10_000L)),
                            analysis = PlaybackMarkerAnalysisState.Completed,
                            analysisPending = false
                        )
                    )
                ),
                callbacks = playbackCallbacks.copy(onClose = { closes += 1 }),
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier ->
                    Box(modifier.testTag("player-surface"))
                }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player-surface")
            .assertWidthIsEqualTo(640.dp)
            .assertHeightIsEqualTo(360.dp)
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesManage))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("playback-settings-sheet").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `rtl two hundred percent keeps overlay controls and settings reachable`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption",
                        chapters = PlaybackChaptersUi.Loaded(
                            chapters = listOf(PlaybackChapterUi("c1", "One", 10_000L)),
                            analysis = PlaybackMarkerAnalysisState.Completed,
                            analysisPending = false
                        )
                    )
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("Player settings").assertDoesNotExist()
        composeRule.onNodeWithText("Play").assertDoesNotExist()
    }

    @Test
    fun `back dismisses settings sheet before closing playback`() {
        val controls = controls()
        var closes = 0
        val owner = BackDispatcherFixture()
        setPlaybackContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                BackHandler { closes += 1 }
                Player(
                    controls,
                    state = playingVideo.copy(extras = PlaybackExtrasUi(available = true)),
                    callbacks = playbackCallbacks.copy(onClose = { closes += 1 })
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.waitForIdle()

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("playback-settings-sheet").assertDoesNotExist()
        assertEquals(0, closes)

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test
    fun `system back on settings dialog dismisses sheet without leaving playback`() {
        val controls = controls()
        var closes = 0
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(extras = PlaybackExtrasUi(available = true)),
                callbacks = playbackCallbacks.copy(onClose = { closes += 1 })
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.waitForIdle()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("playback-settings-sheet").assertDoesNotExist()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test
    fun `back closes playback while controls are hidden`() {
        val controls = controls()
        var closes = 0
        val owner = BackDispatcherFixture()
        setPlaybackContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                BackHandler { closes += 1 }
                Player(
                    controls,
                    callbacks = playbackCallbacks.copy(onClose = { closes += 1 })
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertTransportHidden()
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, closes)
    }
}
