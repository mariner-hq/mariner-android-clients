package blue.mariner.mariner.party

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartyChatToast
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartyReactionBurst
import blue.mariner.mariner.playback.formatPlaybackTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class PartyLiveScreensTest : PartyLiveScreenFixture() {
    @Test
    fun `live loading state exposes progress text and accessibility`() {
        render(state = { PartyLiveUiState(phase = PartyLivePhase.Loading) })
        composeRule.onNodeWithText(context.getString(R.string.playback_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_loadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `live ended and failed overlays close without crashing`() {
        var closed = 0
        render(
            state = {
                PartyLiveUiState(phase = PartyLivePhase.Ended(PartyEndReason.StreamFailed))
            },
            onCloseAfterEnd = { closed += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.party_partyEnded))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_streamFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_close)).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `live failed overlay shows typed failure message retry and close`() {
        var closed = 0
        var retries = 0
        render(
            state = {
                PartyLiveUiState(phase = PartyLivePhase.Failed("The stream did not become ready"))
            },
            onCloseAfterEnd = { closed += 1 },
            onRetry = { retries += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.party_couldNotPlay))
            .assertIsDisplayed()
        composeRule.onNodeWithText("The stream did not become ready").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_retry))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText(context.getString(R.string.playback_close)).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `terminal transition dismisses an open chat sheet and blocks post-end controls`() {
        var state by mutableStateOf(readyLiveState())
        var reactions = 0
        render(
            state = { state },
            onReaction = { reactions += 1 }
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_chatOpen))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_chatTitle))
            .assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.copy(phase = PartyLivePhase.PlaybackEnded)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.party_chatTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.playback_ended))
            .assertIsDisplayed()
        assertEquals(0, reactions)
    }

    @Test
    fun `terminal transition dismisses an open settings sheet`() {
        var state by mutableStateOf(readyLiveState())
        render(state = { state })
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_quality)).assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.copy(phase = PartyLivePhase.Ended(PartyEndReason.StreamFailed))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.party_quality))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.party_partyEnded))
            .assertIsDisplayed()
    }

    @Test
    fun `live ready state exposes top bar controls accessibility and toasts`() {
        var leaves = 0
        var toggles = 0
        var seeks = 0.0
        var skips = 0.0
        var dismissedToast: Long? = null
        var chatOpened: Boolean? = null
        val emoji = "\uD83D\uDD25"
        val state = readyLiveState().copy(
            actionError = "Action failed",
            chat = PartyChatUiState(
                messages = listOf(samplePartyChatMessage(id = 1, name = "Bob", body = "Hi")),
                unreadCount = 2,
                toasts = listOf(PartyChatToast(1, "user-2", "Bob", "Hi")),
                visibleReactions = listOf(PartyReactionBurst(2, emoji))
            )
        )
        render(
            state = { state },
            onRequestLeave = { leaves += 1 },
            onTogglePlayPause = { toggles += 1 },
            onSeek = { seeks = it },
            onSkip = { skips = it },
            onChatOpenChange = { chatOpened = it },
            onDismissToast = { dismissedToast = it }
        )
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_live)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_synced))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_watchingFormat, 2)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_chatOpenUnreadFormat, 2)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_leaveParty))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, leaves)
        composeRule.onNodeWithText(context.getString(R.string.playback_pause))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, toggles)
        composeRule.onNodeWithText(context.getString(R.string.party_goBack10)).performClick()
        assertEquals(-10.0, skips, 1.0)
        composeRule.onNodeWithText(context.getString(R.string.party_goForward10)).performClick()
        assertEquals(10.0, skips, 1.0)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.playback_seekDescription,
                formatPlaybackTime(30_000L),
                formatPlaybackTime(120_000L)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_timePosition, "0:30", "2:00")
        )
            .assertIsDisplayed()
        composeRule.onNodeWithText("Action failed").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.party_chatPreviewFormat, "Bob", "Hi")
        ).assertIsDisplayed().performClick()
        assertEquals(1L, dismissedToast)
        composeRule.onNodeWithText(context.getString(R.string.party_chatTitle))
            .assertIsDisplayed()
        composeRule.waitForIdle()
        assertEquals(true, chatOpened)
        assertEquals(0.0, seeks, 0.0)
    }

    @Test
    fun `live paused card shows paused by actor and resume action`() {
        var toggles = 0
        val state = readyLiveState().copy(
            isPlaying = false,
            pausedBy = PartyMember("user-2", "Bob")
        )
        render(
            state = { state },
            onTogglePlayPause = { toggles += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.party_pausedByFormat, "Bob"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_resumeTogether))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, toggles)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic large font live player renders localized labels and touch targets`() {
        val state = readyLiveState().copy(
            chat = PartyChatUiState(unreadCount = 1)
        )
        render(state = { state })
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_leaveParty))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_chatOpenUnreadFormat, 1)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.party_live)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_pause))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}
