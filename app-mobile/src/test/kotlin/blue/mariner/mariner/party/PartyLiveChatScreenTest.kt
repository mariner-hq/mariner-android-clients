package blue.mariner.mariner.party

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyReactionBurst
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class PartyLiveChatScreenTest : PartyLiveScreenFixture() {
    @Test
    @Config(qualifiers = "de-w640dp-h320dp-land", fontScale = 2f)
    fun `short chat keeps history visible and composer reachable after a send error`() {
        var sends = 0
        val chat = PartyChatUiState(
            messages = listOf(samplePartyChatMessage(body = "Hello")),
            draft = "Hello again",
            sendFailed = true
        )
        render(state = { readyLiveState().copy(chat = chat) }, onSendChat = { sends++ })
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_chatOpen))
            .performClick()
        composeRule.onNodeWithText("Hello").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_send))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, sends)
    }

    @Test
    fun `reaction flyover is hidden under reduced motion`() {
        val state = readyLiveState().copy(
            chat = PartyChatUiState(
                visibleReactions = listOf(PartyReactionBurst(1, "\uD83D\uDD25"))
            )
        )
        render(
            state = { state },
            reducedMotion = true
        )
        composeRule.onNodeWithTag("party-reaction-flyover").assertDoesNotExist()
    }

    @Test
    fun `reaction flyover renders when motion is allowed but stays decorative`() {
        val state = readyLiveState().copy(
            chat = PartyChatUiState(
                visibleReactions = listOf(PartyReactionBurst(1, "\uD83D\uDD25"))
            )
        )
        render(
            state = { state },
            reducedMotion = false
        )
        composeRule.onNodeWithTag("party-reaction-flyover").assertExists()
    }

    @Test
    fun `chat sheet shows empty state history self label reactions and composer states`() {
        var reactions = 0
        var sends = 0
        val message =
            samplePartyChatMessage(id = 1, userId = "user-1", name = "Alex", body = "Hello")
        val reaction = samplePartyChatMessage(
            id = 2,
            kind = PartyChatKind.Reaction,
            userId = "user-2",
            name = "Bob",
            body = "\uD83D\uDD25"
        )
        val state = readyLiveState().copy(
            chat = PartyChatUiState(
                messages = listOf(message, reaction),
                draft = "Hi",
                pendingCount = 0,
                sendFailed = true,
                unreadCount = 2
            )
        )
        render(
            state = { state },
            onSendChat = { sends += 1 },
            onReaction = { reactions += 1 }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_chatOpenUnreadFormat, 2)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_chatTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_you)).assertIsDisplayed()
        composeRule.onNodeWithText("Hello").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.party_chatReactedLineFormat, "Bob", "\uD83D\uDD25")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_chatSendFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_chatReactWithFormat, "\u2764\uFE0F")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, reactions)
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_send))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, sends)
    }

    @Test
    fun `chat sheet empty state and pending count disable send`() {
        val state = readyLiveState().copy(
            chat = PartyChatUiState(draft = "Hello", pendingCount = 2, unreadCount = 2)
        )
        render(state = { state })
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_chatOpenUnreadFormat, 2)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_chatEmptyRoom))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_chatPending, 2))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_send))
            .assertIsNotEnabled()
    }
}
