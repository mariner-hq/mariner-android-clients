package blue.mariner.mariner.party

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class PartyLiveSettingsScreenTest : PartyLiveScreenFixture() {
    @Test
    @Config(qualifiers = "ar-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `enlarged player settings lead with shared subtitles and scroll to the quality note`() {
        val state = readyLiveState().copy(
            subtitles = PartySharedSubtitleUiState(phase = PartySubtitleDiscoveryPhase.Failed)
        )
        var retries = 0
        render(state = { state }, onRetrySubtitles = { retries++ })
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesSection))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText(context.getString(R.string.party_qualityNote))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_close))
            .assertIsDisplayed().performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_qualityNote))
            .assertDoesNotExist()
    }

    @Test
    fun `settings sheet shows honest quality speed and shared subtitle controls`() {
        var selected: String? = null
        var cleared = 0
        val track = PlaybackSubtitleTrack(
            id = "pgs-1",
            mediaItemId = "item-1",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            forced = true,
            hearingImpaired = true,
            language = "en",
            title = "English"
        )
        val state = readyLiveState().copy(
            sharedTierNames = listOf("720p", "1080p"),
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Loaded,
                burnableTracks = listOf(track),
                sharedTrackId = "pgs-1",
                effectiveTrackId = "pgs-1",
                isUpdating = true,
                requestFailed = true
            )
        )
        render(
            state = { state },
            onSelectSubtitle = { selected = it },
            onClearSubtitle = { cleared += 1 }
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_quality)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_qualityNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_playbackSpeed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_speedNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.party_sharedTiersFormat, "720p, 1080p")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_sharedSubtitlesNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(track.label).assertIsDisplayed()
        composeRule.onNodeWithText(
            listOf(
                context.getString(R.string.playback_trackFlagForced),
                context.getString(R.string.playback_trackFlagHearingImpaired)
            ).joinToString(context.getString(R.string.common_listSeparator))
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_sharedSubtitlesUpdating))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_sharedSubtitlesFailed))
            .assertIsDisplayed()
        assertEquals(null, selected)
        composeRule.onNodeWithText(context.getString(R.string.party_sharedSubtitlesClear))
            .assertIsNotEnabled()
        assertEquals(0, cleared)
    }

    @Test
    fun `settings sheet selects burnable track and clears shared subtitle`() {
        var selected: String? = null
        var cleared = 0
        val track = PlaybackSubtitleTrack(
            id = "pgs-1",
            mediaItemId = "item-1",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            language = "en",
            title = "English"
        )
        val state = readyLiveState().copy(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Loaded,
                burnableTracks = listOf(track),
                sharedTrackId = null,
                effectiveTrackId = null
            )
        )
        render(
            state = { state },
            onSelectSubtitle = { selected = it },
            onClearSubtitle = { cleared += 1 }
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesSelected))
            .assertIsDisplayed()
        composeRule.onNodeWithText(track.label).performClick()
        assertEquals("pgs-1", selected)
        assertEquals(0, cleared)
    }

    @Test
    fun `settings sheet empty failed and retry states are honest`() {
        var retried = 0
        val state = readyLiveState().copy(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Failed
            )
        )
        render(
            state = { state },
            onRetrySubtitles = { retried += 1 }
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        assertEquals(0, retried)
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retried)
    }

    @Test
    fun `settings sheet shows honest empty shared subtitle state`() {
        val state = readyLiveState().copy(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Loaded,
                burnableTracks = emptyList()
            )
        )
        render(state = { state })
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_sharedSubtitlesNone))
            .assertIsDisplayed()
    }
}
