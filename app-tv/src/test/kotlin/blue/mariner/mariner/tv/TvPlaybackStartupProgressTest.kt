package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvPlaybackStartupProgressTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = FakeTvPlaybackEngine()
    private val gateway = FakeTvGateway().apply {
        profile = PlaybackProfile(0, 95)
        val watched = sampleTvPlaybackState(positionSeconds = 120.0, completed = true)
        val initial = PlaybackSyncResponse(1, "user-1", 4, watched, "current", true, "launch")
        snapshot = initial
        syncHandler = {
            initial.copy(revision = 5, state = sampleTvPlaybackState(), outcome = "applied")
        }
    }

    @Test
    fun `closing while loading leaves watched intact at zero floor`() = runTest {
        val player = createTvPlaybackViewModel(context, gateway, engine = engine)
        player.loadAndAwaitPrepare(engine, "Arrival")
        player.close()
        assertEquals(emptyList<String>(), gateway.mutations.map { it.intent })
    }

    @Test
    fun `ready at zero does not replay until an explicit seek`() = runTest {
        val ticker = FakeTvPlaybackTicker()
        val player = createTvPlaybackViewModel(context, gateway, engine = engine, ticker = ticker)
        player.loadAndAwaitPrepare(engine, "Arrival")
        player.emitReadyAndAwaitState(engine)
        ticker.tick()
        assertTrue(gateway.mutations.isEmpty())
        player.seekTo(0)
        assertEquals(listOf("replay"), gateway.mutations.map { it.intent })
        assertEquals(0.0, requireNotNull(gateway.mutations.single().positionSeconds), 0.0)
        player.close()
    }

    @Test
    fun `failed HLS before prepare leaves watched intact at zero floor`() = runTest {
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = { throw MarinerError.Server(500) }
        val player = createTvPlaybackViewModel(context, gateway, engine = engine)
        player.load("item-1", "Arrival")
        player.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        player.close()
        assertTrue(gateway.startHlsRequests.isNotEmpty())
        assertTrue(engine.prepares.isEmpty())
        assertEquals(emptyList<String>(), gateway.mutations.map { it.intent })
    }
}
