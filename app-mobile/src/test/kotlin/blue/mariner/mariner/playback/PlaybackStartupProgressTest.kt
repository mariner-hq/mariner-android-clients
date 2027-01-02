package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PlaybackStartupProgressTest : PlaybackViewModelFixture() {
    private fun watchedPlayer(): PlaybackViewModel {
        val watched = samplePlaybackState(positionSeconds = 100.0, completed = true)
        val initial = PlaybackSyncResponse(1, "user-1", 4, watched, "current", true, "launch")
        gateway.snapshot = initial
        gateway.syncHandler = {
            initial.copy(revision = 5, state = samplePlaybackState(), outcome = "applied")
        }
        return mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            ticker = ticker,
            preferences = PlaybackPreferences(profile = PlaybackProfile(0, 95))
        )
    }

    @Test
    fun `minimize and expand preserve paused position launch and single writer`() = runTest {
        val player = watchedPlayer()
        player.loadReady("Arrival", 100_000)
        engine.positionMs = 32_000L
        player.minimize()
        player.togglePlayPause()
        player.showFullscreen("item-1", "Arrival")
        assertFalse(player.uiState.value.isPlaying)
        assertEquals(32_000L, player.uiState.value.positionMs)
        assertEquals(1, engine.prepares.size)
        assertEquals(1, gateway.launches.count { it })
        assertEquals(1, gateway.mutations.size)
        player.minimize()
        player.togglePlayPause()
        player.onBackground()
        player.onForeground()
        assertFalse(player.uiState.value.isPlaying)
        player.close()
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `closing while loading leaves watched intact at zero floor`() = runTest {
        val player = watchedPlayer()
        player.prepareFirst("Arrival")
        player.close()
        assertEquals(emptyList<String>(), gateway.mutations.map { it.intent })
    }

    @Test
    fun `failed HLS before prepare leaves watched intact at zero floor`() = runTest {
        pendingProbe()
        gateway.startHlsHandler = { throw MarinerError.Server(500) }
        val player = watchedPlayer()
        player.load("item-1", "Arrival")
        player.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        player.close()
        assertTrue(gateway.startHlsRequests.isNotEmpty())
        assertTrue(engine.prepares.isEmpty())
        assertEquals(emptyList<String>(), gateway.mutations.map { it.intent })
    }

    @Test
    fun `first positive position replays even below one second`() = runTest {
        val player = watchedPlayer()
        player.loadReady("Arrival", 100_000)
        ticker.tick()
        engine.positionMs = 1
        player.close()
        assertEquals(listOf("replay"), gateway.mutations.map { it.intent })
        assertEquals(0.001, requireNotNull(gateway.mutations.single().positionSeconds), 0.0)
    }
}
