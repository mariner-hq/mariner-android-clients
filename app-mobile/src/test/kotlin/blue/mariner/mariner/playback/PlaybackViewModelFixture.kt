package blue.mariner.mariner.playback

import android.content.Context
import androidx.annotation.StringRes
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.session.SessionGateway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule

/** JUnit creates a fresh set of collaborators per case. The rule owns every player it builds. */
internal abstract class PlaybackViewModelFixture {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val gateway = FakePlaybackGateway()
    protected val engine = FakePlaybackEngine()
    protected val ticker = FakePlaybackTicker()
    protected val session = FakeSessionGateway()

    protected fun createPlayer(
        timing: PlaybackTiming = testPlaybackTiming,
        capabilities: PlaybackCapabilities = PlaybackCapabilities(),
        session: SessionGateway = this.session
    ) = mainDispatcherRule.createPlaybackViewModel(
        context = context,
        gateway = gateway,
        engine = engine,
        session = session,
        ticker = ticker,
        timing = timing,
        capabilities = capabilities
    )

    protected fun pendingProbe() {
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
    }

    protected fun resumedHls(positionSeconds: Double) {
        pendingProbe()
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = positionSeconds, durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            val index = gateway.startHlsRequests.size
            hlsResponse(
                request,
                sessionId = "hls-session-$index",
                durationSeconds = 300.0,
                masterUrl = "/api/v1/hls/session-$index/master.m3u8"
            )
        }
    }

    protected suspend fun PlaybackViewModel.prepareFirst(title: String, itemId: String = "item-1") {
        load(itemId, title)
        awaitCondition { engine.prepares.size == 1 }
    }

    protected suspend fun PlaybackViewModel.loadReady(title: String, durationMs: Long? = null) {
        prepareFirst(title)
        if (durationMs != null) engine.duration = durationMs
        engine.emit(PlaybackEngineEvent.Ready)
        uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
    }

    protected suspend fun PlaybackViewModel.assertFailure(@StringRes expected: Int): String {
        val failed = uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        val message = (failed.phase as PlaybackUiPhase.Failed).message
        assertEquals(context.getString(expected), message)
        return message
    }

    protected fun assertExpired() {
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    protected suspend fun assertSingleDelete(sessionId: String) {
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals(sessionId, gateway.endHlsRequests.single().sessionId)
    }
}

internal fun hdrTechnicalInfo(itemId: String = "item-1", durationSeconds: Double = 300.0) =
    sampleTechnicalInfo(
        itemId = itemId,
        videoCodec = "h264",
        videoPixFmt = "yuv420p10le",
        sourceHdr = true,
        highBitDepth = true,
        hdrOutputAvailable = true,
        hdrOutputCodec = "hevc",
        durationSeconds = durationSeconds
    )
