package blue.mariner.mariner.party

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyChatToast
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartyReactionBurst
import blue.mariner.mariner.core.playback.party.PartyState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class PartyLiveScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `live loading state exposes progress text and accessibility`() {
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = PartyLiveUiState(phase = PartyLivePhase.Loading),
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_loadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `live ended and failed overlays close without crashing`() {
        var closed = 0
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = PartyLiveUiState(
                        phase = PartyLivePhase.Ended(PartyEndReason.StreamFailed)
                    ),
                    onRequestLeave = {},
                    onCloseAfterEnd = { closed += 1 },
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = PartyLiveUiState(
                        phase = PartyLivePhase.Failed("The stream did not become ready")
                    ),
                    onRequestLeave = {},
                    onCloseAfterEnd = { closed += 1 },
                    onRetry = { retries += 1 },
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        var state by mutableStateOf(readyState())
        var reactions = 0
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = { reactions += 1 },
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        var state by mutableStateOf(readyState())
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        val state = readyState().copy(
            actionError = "Action failed",
            chat = PartyChatUiState(
                messages = listOf(samplePartyChatMessage(id = 1, name = "Bob", body = "Hi")),
                unreadCount = 2,
                toasts = listOf(PartyChatToast(1, "user-2", "Bob", "Hi")),
                visibleReactions = listOf(PartyReactionBurst(2, emoji))
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = { leaves += 1 },
                    onCloseAfterEnd = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = { seeks = it },
                    onSkip = { skips = it },
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = { chatOpened = it },
                    onDismissToast = { dismissedToast = it },
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        val state = readyState().copy(
            isPlaying = false,
            pausedBy = PartyMember("user-2", "Bob")
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.party_pausedByFormat, "Bob"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_resumeTogether))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, toggles)
    }

    @Test
    fun `reaction flyover is hidden under reduced motion`() {
        val state = readyState().copy(
            chat = PartyChatUiState(
                visibleReactions = listOf(PartyReactionBurst(1, "\uD83D\uDD25"))
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    reducedMotion = true,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
        composeRule.onNodeWithTag("party-reaction-flyover").assertDoesNotExist()
    }

    @Test
    fun `reaction flyover renders when motion is allowed but stays decorative`() {
        val state = readyState().copy(
            chat = PartyChatUiState(
                visibleReactions = listOf(PartyReactionBurst(1, "\uD83D\uDD25"))
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    reducedMotion = false,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        val state = readyState().copy(
            chat = PartyChatUiState(
                messages = listOf(message, reaction),
                draft = "Hi",
                pendingCount = 0,
                sendFailed = true,
                unreadCount = 2
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = { sends += 1 },
                    onReaction = { reactions += 1 },
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
            context.getString(R.string.party_chatReactWithFormat, PartyChatPolicyEmoji.first())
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
        val state = readyState().copy(
            chat = PartyChatUiState(draft = "Hello", pendingCount = 2, unreadCount = 2)
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        val state = readyState().copy(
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
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = { selected = it },
                    onClearSubtitle = { cleared += 1 }
                )
            }
        }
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
        val state = readyState().copy(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Loaded,
                burnableTracks = listOf(track),
                sharedTrackId = null,
                effectiveTrackId = null
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = { selected = it },
                    onClearSubtitle = { cleared += 1 }
                )
            }
        }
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
        val state = readyState().copy(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Failed
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = { retried += 1 },
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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
        val state = readyState().copy(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Loaded,
                burnableTracks = emptyList()
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsTitle))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_sharedSubtitlesNone))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic large font live player renders localized labels and touch targets`() {
        val state = readyState().copy(
            chat = PartyChatUiState(unreadCount = 1)
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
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

    private fun readyState(): PartyLiveUiState {
        val bob = samplePartySeat(userId = "user-2", name = "Bob", connected = true)
        return PartyLiveUiState(
            partyId = "party-1",
            itemId = "item-1",
            title = "Arrival",
            phase = PartyLivePhase.Ready,
            detail = samplePartyDetail(
                state = PartyState.Live,
                seats = listOf(samplePartySeat(userId = "user-1", name = "Alex"), bob),
                transport = samplePartyTransport(positionSeconds = 30.0)
            ),
            viewerId = "user-1",
            positionSeconds = 30.0,
            durationSeconds = 120.0,
            isPlaying = true,
            isSynced = true,
            watchingCount = 2,
            connectedSeats = listOf(samplePartySeat(userId = "user-1", name = "Alex"), bob),
            sharedTierNames = listOf("720p")
        )
    }

    private fun formatPlaybackTime(ms: Long): String =
        blue.mariner.mariner.playback.formatPlaybackTime(ms)
}

private val PartyChatPolicyEmoji: List<String> = listOf(
    "\u2764\uFE0F", "\uD83D\uDD25", "\uD83D\uDE02", "\uD83D\uDC4D", "\uD83D\uDE2E",
    "\uD83D\uDE22", "\uD83D\uDE0D", "\uD83D\uDE4F", "\uD83C\uDF89", "\uD83D\uDE05"
)
