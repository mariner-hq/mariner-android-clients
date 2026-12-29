package blue.mariner.mariner.party

import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.playback.PlaybackEngineEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveInteractionTest : PartyLiveViewModelFixture() {
    @Test
    fun `shared subtitle selection sends normalized control and observes session echo`() = runTest {
        gateway.subtitlesHandler = {
            listOf(
                PlaybackSubtitleTrack(
                    id = "pgs-1",
                    mediaItemId = "item-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true,
                    language = "en",
                    title = "English"
                )
            )
        }
        sleeper = ManualPartySleeper()
        loadPrepared()
        viewModel.uiState.awaitState {
            it.subtitles.phase == PartySubtitleDiscoveryPhase.Loaded
        }
        assertEquals(
            listOf("pgs-1"),
            viewModel.uiState.value.subtitles.burnableTracks.map {
                it.id
            }
        )

        viewModel.selectSharedSubtitle("pgs-1")
        viewModel.uiState.awaitState { it.subtitles.isUpdating }
        assertEquals(
            PartyControlAction.SetSubtitle("pgs-1"),
            gateway.controlRequests.last().second
        )
        assertEquals("pgs-1", viewModel.uiState.value.subtitles.effectiveTrackId)

        emitTransport(
            sessionId = "party-session-1",
            startSeconds = 10.0,
            position = 30.0,
            playing = true,
            subtitleTrackId = "pgs-1"
        )
        val updated = viewModel.uiState.awaitState {
            it.subtitles.sharedTrackId == "pgs-1" && !it.subtitles.isUpdating
        }
        assertEquals("pgs-1", updated.subtitles.effectiveTrackId)

        viewModel.clearSharedSubtitle()
        viewModel.uiState.awaitState { it.subtitles.isUpdating }
        assertEquals(PartyControlAction.SetSubtitle(null), gateway.controlRequests.last().second)
        emitTransport(
            sessionId = "party-session-1",
            startSeconds = 10.0,
            position = 30.0,
            playing = true,
            subtitleTrackId = null
        )
        viewModel.uiState.awaitState { it.subtitles.sharedTrackId == null }
    }

    @Test
    fun `chat events update unread toasts and reactions and opening chat clears them`() = runTest {
        loadReady()

        stream.tryEmit(
            roomFrame(
                "party.chat",
                """{"event":"party.chat","message":{"id":1,"kind":"text",
                    "user_id":"user-2","display_name":"Bob","body":"Hi"}}"""
            )
        )
        val text = viewModel.uiState.awaitState { it.chat.unreadCount == 1 }
        assertEquals(1, text.chat.toasts.size)

        stream.tryEmit(
            roomFrame(
                "party.chat",
                """{"event":"party.chat","message":{"id":2,"kind":"reaction",
                    "user_id":"user-2","display_name":"Bob","body":"\uD83D\uDD25"}}"""
            )
        )
        val reaction = viewModel.uiState.awaitState { it.chat.visibleReactions.isNotEmpty() }
        assertEquals(1, reaction.chat.unreadCount)
        assertEquals(1, reaction.chat.toasts.size)

        viewModel.onChatOpenChanged(true)
        val open = viewModel.uiState.awaitState { it.chat.unreadCount == 0 }
        assertTrue(open.chat.toasts.isEmpty())

        viewModel.onChatDraftChanged("Hello")
        viewModel.sendChat()
        viewModel.uiState.awaitState {
            gateway.chatRequests.any { it.second == PartyChatKind.Text && it.third == "Hello" }
        }
    }

    @Test
    fun `terminal party state guards chat reactions controls and shared subtitles`() = runTest {
        gateway.subtitlesHandler = {
            listOf(
                PlaybackSubtitleTrack(
                    id = "pgs-1",
                    mediaItemId = "item-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        loadPrepared()
        viewModel.uiState.awaitState {
            it.subtitles.phase == PartySubtitleDiscoveryPhase.Loaded
        }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
        viewModel.onChatDraftChanged("blocked")
        viewModel.sendChat()
        viewModel.sendReaction("\uD83D\uDD25")
        viewModel.selectSharedSubtitle("pgs-1")
        viewModel.clearSharedSubtitle()
        viewModel.retrySharedSubtitles()
        viewModel.togglePlayback()
        viewModel.seekTo(30.0)
        runCurrent()
        assertTrue(gateway.chatRequests.isEmpty())
        assertTrue(gateway.controlRequests.isEmpty())
        assertEquals(PartyLivePhase.PlaybackEnded, viewModel.uiState.value.phase)
        viewModel.onBackground()
    }

    @Test
    fun `background during a pending chat send restores the text draft`() = runTest {
        val chatGate = CompletableDeferred<Unit>()
        gateway.chatHandler = { _, _, _ -> chatGate.await() }
        loadReady()

        viewModel.onChatDraftChanged("Pending message")
        viewModel.sendChat()
        viewModel.uiState.awaitState { it.chat.pendingCount == 1 }
        assertEquals("", viewModel.uiState.value.chat.draft)

        viewModel.onBackground()
        val restored = viewModel.uiState.awaitState { it.chat.draft == "Pending message" }
        assertEquals(0, restored.chat.pendingCount)
        assertEquals(1, gateway.chatRequests.size)
        chatGate.complete(Unit)
    }
}
