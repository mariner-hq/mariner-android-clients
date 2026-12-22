package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyControlAction
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartySharedSubtitleControllerTest {
    @Test
    fun `discovers and filters verified burnable tracks for the current item`() = runTest {
        val gateway = FakePartyGateway()
        gateway.subtitlesHandler = { tracks() }
        val sent = mutableListOf<PartyControlAction>()
        val states = mutableListOf<PartySharedSubtitleUiState>()
        val controller = createController(gateway, states, sendControl = {
            sent += it
            true
        })

        controller.discover("item-1")
        runCurrent()

        val state = states.last()
        assertEquals(PartySubtitleDiscoveryPhase.Loaded, state.phase)
        assertEquals(listOf("pgs-1"), state.burnableTracks.map { it.id })
        assertTrue(sent.isEmpty())
        controller.dispose()
    }

    @Test
    fun `discovery failure exposes failed with retry and 401 routes expiry`() = runTest {
        val gateway = FakePartyGateway()
        var calls = 0
        gateway.subtitlesHandler = {
            calls += 1
            if (calls == 1) throw MarinerError.Server(500) else tracks()
        }
        var unauthorized = 0
        val states = mutableListOf<PartySharedSubtitleUiState>()
        val controller = createController(
            gateway,
            states,
            sendControl = { true },
            onUnauthorized = { unauthorized += 1 }
        )
        controller.discover("item-1")
        runCurrent()
        assertEquals(PartySubtitleDiscoveryPhase.Failed, states.last().phase)
        assertEquals(0, unauthorized)

        controller.retry()
        runCurrent()
        assertEquals(PartySubtitleDiscoveryPhase.Loaded, states.last().phase)
        assertEquals(2, gateway.subtitleRequests.size)

        gateway.subtitlesHandler = { throw MarinerError.Unauthorized() }
        controller.discover("item-1")
        runCurrent()
        assertEquals(PartySubtitleDiscoveryPhase.Failed, states.last().phase)
        assertEquals(1, unauthorized)
        controller.dispose()
    }

    @Test
    fun `selects only verified burnable ids and observes server confirmation`() = runTest {
        val gateway = FakePartyGateway()
        gateway.subtitlesHandler = { tracks() }
        val sent = mutableListOf<PartyControlAction>()
        val states = mutableListOf<PartySharedSubtitleUiState>()
        val sleeper = ManualPartySleeper()
        val controller = createController(
            gateway,
            states,
            sleeper = sleeper,
            sendControl = {
                sent += it
                true
            }
        )
        controller.discover("item-1")
        runCurrent()

        controller.selectTrack("text-1", 120.0)
        controller.selectTrack("pgs-other", 120.0)
        controller.selectTrack("pgs-1", 120.0)
        runCurrent()
        assertEquals(listOf<PartyControlAction>(PartyControlAction.SetSubtitle("pgs-1")), sent)
        assertTrue(states.last().isUpdating)
        assertEquals("pgs-1", states.last().effectiveTrackId)

        controller.observeSharedTrack("other")
        assertTrue(states.last().isUpdating)
        controller.observeSharedTrack("pgs-1")
        assertFalse(states.last().isUpdating)
        assertEquals("pgs-1", states.last().sharedTrackId)
        assertEquals("pgs-1", states.last().effectiveTrackId)
        assertFalse(states.last().requestFailed)

        controller.clear(120.0)
        runCurrent()
        assertEquals(PartyControlAction.SetSubtitle(null), sent.last())
        assertTrue(states.last().isUpdating)
        assertNull(states.last().effectiveTrackId)
        controller.observeSharedTrack(null)
        assertFalse(states.last().isUpdating)
        assertNull(states.last().sharedTrackId)
        controller.dispose()
    }

    @Test
    fun `send failure clears pending and sets request failed`() = runTest {
        val gateway = FakePartyGateway()
        gateway.subtitlesHandler = { tracks() }
        val states = mutableListOf<PartySharedSubtitleUiState>()
        val controller = createController(gateway, states, sendControl = { false })
        controller.discover("item-1")
        runCurrent()

        controller.selectTrack("pgs-1", 120.0)
        runCurrent()

        assertFalse(states.last().isUpdating)
        assertTrue(states.last().requestFailed)
        assertEquals(null, states.last().effectiveTrackId)
        controller.dispose()
    }

    @Test
    fun `pending request expires after the burn timeout`() = runTest {
        val gateway = FakePartyGateway()
        gateway.subtitlesHandler = { tracks() }
        val sleeper = ManualPartySleeper()
        val states = mutableListOf<PartySharedSubtitleUiState>()
        val controller =
            createController(gateway, states, sleeper = sleeper, sendControl = { true })
        controller.discover("item-1")
        runCurrent()
        controller.observeSharedTrack("pgs-old")

        controller.selectTrack("pgs-1", 120.0)
        runCurrent()
        assertTrue(states.last().isUpdating)
        assertEquals(5000L, sleeper.requests.tryReceive().getOrNull())

        sleeper.release()
        runCurrent()
        assertFalse(states.last().isUpdating)
        assertEquals("pgs-old", states.last().effectiveTrackId)
        controller.dispose()
    }

    @Test
    fun `dispose cancels discovery and pending timeout jobs`() = runTest {
        val gateway = FakePartyGateway()
        var releaseDiscovery = kotlinx.coroutines.CompletableDeferred<Unit>()
        gateway.subtitlesHandler = {
            releaseDiscovery.await()
            tracks()
        }
        val sleeper = ManualPartySleeper()
        val states = mutableListOf<PartySharedSubtitleUiState>()
        val controller =
            createController(gateway, states, sleeper = sleeper, sendControl = { true })
        controller.discover("item-1")
        runCurrent()
        assertEquals(PartySubtitleDiscoveryPhase.Loading, states.last().phase)
        controller.dispose()
        releaseDiscovery.complete(Unit)
        runCurrent()
        assertEquals(PartySubtitleDiscoveryPhase.Loading, states.last().phase)
    }

    private fun TestScope.createController(
        gateway: FakePartyGateway,
        states: MutableList<PartySharedSubtitleUiState>,
        sleeper: PartySleeper = FakePartySleeper(),
        onUnauthorized: () -> Unit = {},
        sendControl: suspend (PartyControlAction) -> Boolean
    ): PartySharedSubtitleController = PartySharedSubtitleController(
        gateway = gateway,
        sleeper = sleeper,
        timing = PartyTiming(),
        scope = backgroundScope,
        onChanged = { states += it },
        onUnauthorized = onUnauthorized,
        sendControl = sendControl
    )

    private fun tracks(): List<PlaybackSubtitleTrack> = listOf(
        PlaybackSubtitleTrack(
            id = "text-1",
            mediaItemId = "item-1",
            format = "vtt",
            servable = true
        ),
        PlaybackSubtitleTrack(
            id = "pgs-1",
            mediaItemId = "item-1",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            language = "en",
            title = "English"
        ),
        PlaybackSubtitleTrack(
            id = "pgs-other",
            mediaItemId = "item-2",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true
        ),
        PlaybackSubtitleTrack(
            id = "dvd-not-burnable",
            mediaItemId = "item-1",
            format = "dvd_subtitle",
            servable = false,
            burnable = false
        )
    )
}
