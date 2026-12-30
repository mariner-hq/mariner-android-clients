package blue.mariner.mariner.party

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class PartyScreensTest : PartyScreenFixture() {
    private fun showParties(
        state: PartyDiscoveryState,
        onRetry: () -> Unit = {},
        onOpenParty: (String) -> Unit = {}
    ) {
        setPartyContent {
            PartiesScreen(state, onBack = {}, onRetry = onRetry, onOpenParty = onOpenParty)
        }
    }

    private fun showLobby(
        state: PartyLobbyUiState,
        onRetry: () -> Unit = {},
        onJoin: () -> Unit = {},
        onConfirmJoinLive: () -> Unit = {},
        onDismissJoinLive: () -> Unit = {},
        onToggleReady: () -> Unit = {},
        onStart: () -> Unit = {},
        onLeave: () -> Unit = {},
        onWatchLive: () -> Unit = {},
        onOpenItem: (String) -> Unit = {},
        keyboard: Boolean = false
    ) {
        setPartyContent(keyboard) {
            PartyLobbyScreen(
                state = state,
                modifier = Modifier.background(MarinerPalette.Background),
                onBack = {},
                onRetry = onRetry,
                onJoin = onJoin,
                onConfirmJoinLive = onConfirmJoinLive,
                onDismissJoinLive = onDismissJoinLive,
                onToggleReady = onToggleReady,
                onStart = onStart,
                onLeave = onLeave,
                onWatchLive = onWatchLive,
                onOpenItem = onOpenItem
            )
        }
    }

    @Test
    @Config(qualifiers = "de-w568dp-h260dp-land", fontScale = 2f)
    fun `party list retry stays reachable below a long failure in landscape`() {
        var retries = 0
        val error = context.getString(R.string.party_actionFailed)
        showParties(PartyDiscoveryState(errorMessage = error), onRetry = { retries++ })
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `enlarged party list gives watching count and title separate lines`() {
        val room = samplePartySummary(title = "Arrival", seatCount = 3)
        showParties(PartyDiscoveryState(summaries = listOf(room), hasLoaded = true))
        val count = composeRule.onNodeWithText(
            context.getString(R.string.party_watchingFormat, 3),
            useUnmergedTree = true
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(room.itemTitle, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(count.bottom <= title.top)
        assertTrue(title.width > count.width)
    }

    @Test
    fun `parties loading screen shows progress and back action`() {
        val loading = PartyDiscoveryState()
        showParties(loading)
        composeRule.onNodeWithText(context.getString(R.string.common_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `parties error exposes retry`() {
        var retries = 0
        showParties(
            PartyDiscoveryState(errorMessage = "Could not reach the server"),
            onRetry = { retries += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.party_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Could not reach the server").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `parties empty state explains how to start a party`() {
        showParties(PartyDiscoveryState(hasLoaded = true))
        composeRule.onNodeWithText(context.getString(R.string.party_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_emptyMessage))
            .assertIsDisplayed()
    }

    @Test
    fun `parties list shows title creator badge seat count label and opens lobby`() {
        var opened: String? = null
        val state = PartyDiscoveryState(
            summaries = listOf(
                samplePartySummary(
                    id = "party-live",
                    itemId = "item-1",
                    title = "Arrival",
                    state = PartyState.Live,
                    seatCount = 4,
                    creatorName = "Alex"
                ),
                samplePartySummary(
                    id = "party-lobby",
                    itemId = "item-2",
                    title = "Dune",
                    state = PartyState.Lobby,
                    seatCount = 1,
                    creatorName = "Bob"
                )
            ),
            hasLoaded = true
        )
        showParties(state, onOpenParty = { opened = it })
        composeRule.onNodeWithText(context.getString(R.string.party_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("Dune").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_live)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_lobby)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_watchingFormat, 4))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_startedByFormat, "Alex"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals("party-live", opened)
    }

    @Test
    fun `lobby loading state shows progress`() {
        showLobby(PartyLobbyUiState(isLoading = true))
        composeRule.onNodeWithText(context.getString(R.string.common_loading))
            .assertIsDisplayed()
    }

    @Test
    fun `lobby ended stream failure shows ended note and back to title`() {
        var openedItem: String? = null
        val state = PartyLobbyUiState(
            ended = true,
            endedReason = PartyEndReason.StreamFailed,
            detail = samplePartyDetail(itemId = "item-1")
        )
        showLobby(state, onOpenItem = { openedItem = it })
        composeRule.onNodeWithText(context.getString(R.string.party_partyEnded))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_streamFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_backToTitle))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("item-1", openedItem)
    }

    @Test
    @Config(qualifiers = "en-w568dp-h260dp-land", fontScale = 1.6f)
    fun `short lobby failure keeps retry reachable with keyboard focus`() {
        var retries = 0
        showLobby(
            PartyLobbyUiState(errorMessage = "Try later"),
            onRetry = { retries++ },
            keyboard = true
        )
        repeat(2) { composeRule.onRoot().performKeyInput { pressKey(Key.Tab) } }
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, retries)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w320dp-h640dp", fontScale = 1.6f)
    fun `narrow Arabic lobby displays the watching count and scrolls to leave`() {
        var leaves = 0
        showLobby(
            PartyLobbyUiState(detail = samplePartyDetail(), viewerId = "user-1"),
            onLeave = { leaves++ }
        )
        composeRule.onNodeWithText(context.getString(R.string.party_watchingFormat, 1))
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.party_leave))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, leaves)
    }

    @Test
    fun `lobby failure without snapshot stays retryable`() {
        var retries = 0
        showLobby(PartyLobbyUiState(errorMessage = "Try later"), onRetry = { retries += 1 })
        composeRule.onNodeWithText(context.getString(R.string.party_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Try later").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `lobby member shows accessible seats presence ready gate and start actions`() {
        var ready = 0
        var started = 0
        val state = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Lobby,
                seats = listOf(
                    samplePartySeat(
                        userId = "user-1",
                        name = "Alex",
                        ready = false,
                        connected = true
                    ),
                    samplePartySeat(
                        userId = "user-2",
                        name = "Bob",
                        ready = false,
                        connected = false
                    )
                )
            ),
            viewerId = "user-1"
        )
        showLobby(state, onToggleReady = { ready += 1 }, onStart = { started += 1 })
        val separator = context.getString(R.string.common_listSeparator)
        composeRule.onNodeWithText("Alex (${context.getString(R.string.party_you)})")
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            listOf(
                "Alex (${context.getString(R.string.party_you)})",
                context.getString(R.string.party_online),
                context.getString(R.string.party_waiting)
            ).joinToString(separator)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            listOf(
                "Bob",
                context.getString(R.string.party_away),
                context.getString(R.string.party_waiting)
            ).joinToString(separator)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_seatsReadyFormat, 0, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_waitingForOthers))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_startWatching))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.party_markReady)).performClick()
        assertEquals(1, ready)
        composeRule.onNodeWithText(context.getString(R.string.party_leave)).performClick()
        assertEquals(0, started)
    }

    @Test
    fun `lobby ready gate enables start and each listed participant can start`() {
        var started = 0
        var live = 0
        val readyState = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Lobby,
                createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
                seats = listOf(
                    samplePartySeat(userId = "user-1", name = "Alex", ready = true),
                    samplePartySeat(userId = "user-2", name = "Bob", ready = true)
                )
            ),
            viewerId = "user-1"
        )
        showLobby(readyState, onStart = { started += 1 }, onWatchLive = { live += 1 })
        composeRule.onNodeWithText(context.getString(R.string.party_everyoneReady))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_startWatching))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, started)
        composeRule.onNodeWithText(context.getString(R.string.party_backToWatching))
            .assertDoesNotExist()
        assertEquals(0, live)
    }

    @Test
    fun `lobby live member sees back to watching and leave`() {
        var live = 0
        var left = 0
        val state = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Live,
                transport = samplePartyTransport()
            ),
            viewerId = "user-1"
        )
        showLobby(state, onWatchLive = { live += 1 }, onLeave = { left += 1 })
        composeRule.onNodeWithText(context.getString(R.string.party_startWatching))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.party_backToWatching))
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_leave)).performClick()
        assertEquals(1, live)
        assertEquals(1, left)
    }

    @Test
    fun `lobby guest joins from the join button`() {
        var joins = 0
        val lobbyState = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Lobby,
                createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            ),
            viewerId = "user-1"
        )
        showLobby(lobbyState, onJoin = { joins += 1 })
        composeRule.onNodeWithText(context.getString(R.string.party_join))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, joins)
    }

    @Test
    fun `lobby join live dialog stays open with typed error while busy`() {
        var confirmations = 0
        var dismissals = 0
        val state = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Live,
                createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            ),
            viewerId = "user-1",
            showJoinLiveConfirm = true,
            isBusy = true,
            actionError = "This party is full."
        )
        showLobby(
            state,
            onConfirmJoinLive = { confirmations += 1 },
            onDismissJoinLive = { dismissals += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.party_joinLiveTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_joinLiveBody))
            .assertIsDisplayed()
        composeRule.onNodeWithText("This party is full.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_joinLive))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.party_cancel))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.party_live))
            .assertIsDisplayed()
        assertEquals(0, confirmations)
        assertEquals(0, dismissals)
    }

    @Test
    fun `lobby membership lost notice is shown to a non member`() {
        val state = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Lobby,
                createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            ),
            viewerId = "user-1",
            membershipLost = true
        )
        showLobby(state)
        composeRule.onNodeWithText(context.getString(R.string.party_notAMember))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic large font lobby renders localized labels and touch targets`() {
        val state = PartyLobbyUiState(
            detail = samplePartyDetail(
                state = PartyState.Lobby,
                seats = listOf(
                    samplePartySeat(userId = "user-1", name = "Alex", ready = true)
                )
            ),
            viewerId = "user-1"
        )
        showLobby(state)
        composeRule.onNodeWithText(context.getString(R.string.party_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_waitingForOthers))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_leave))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.party_startWatching))
            .assertIsNotEnabled()
    }
}
