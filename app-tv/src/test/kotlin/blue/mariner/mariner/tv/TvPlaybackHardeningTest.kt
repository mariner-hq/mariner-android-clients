package blue.mariner.mariner.tv

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.playback.TvPlaybackEngineEvent
import blue.mariner.mariner.tv.playback.TvPlaybackRoute
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class TvPlaybackActivityLifecycleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private class ConfigChangeActivity : Activity() {
        var changingConfigurations = false

        override fun isChangingConfigurations(): Boolean = changingConfigurations
    }

    @Test
    fun `config recreation keeps ready playback active and controllable`() = runTest {
        val application = context.applicationContext as Application
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        val engine = FakeTvPlaybackEngine()
        val firstActivity = Robolectric.buildActivity(ConfigChangeActivity::class.java).setup()
        val viewModel = createTvPlaybackViewModel(
            context = application,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitTvCondition { engine.prepares.size == 1 }
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
        engine.positionMs = 5_000L

        firstActivity.get().changingConfigurations = true
        firstActivity.pause().stop().destroy()

        assertEquals(TvPlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        assertTrue(viewModel.uiState.value.isPlaying)
        assertTrue(engine.releaseCount == 0)
        assertTrue(gateway.endHlsRequests.isEmpty())
        assertTrue(engine.pauseCalls.isEmpty())

        val recreated = Robolectric.buildActivity(ConfigChangeActivity::class.java).setup()
        assertEquals(TvPlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        viewModel.togglePlayPause()
        awaitTvCondition { engine.pauseCalls.size == 1 }
        assertFalse(viewModel.uiState.value.isPlaying)
        assertTrue(engine.releaseCount == 0)
        recreated.pause().stop().destroy()
        viewModel.close()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvPlaybackRouteCompositionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `composition disposal does not close playback and recreated route remains controllable`() {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        var showRoute by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                if (showRoute) {
                    TvPlaybackRoute(
                        itemId = "item-1",
                        title = "Arrival",
                        onBack = {},
                        viewModel = viewModel
                    )
                } else {
                    androidx.compose.material3.Text("Hidden")
                }
            }
        }
        composeRule.waitUntil(5_000) { engine.prepares.size == 1 }
        runBlocking { engine.emit(TvPlaybackEngineEvent.Ready) }
        composeRule.waitUntil(5_000) {
            viewModel.uiState.value.phase == TvPlaybackUiPhase.Ready
        }
        engine.positionMs = 12_000L
        composeRule.runOnIdle { showRoute = false }
        composeRule.waitForIdle()
        assertEquals(TvPlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        assertTrue(gateway.endHlsRequests.isEmpty())

        composeRule.runOnIdle { showRoute = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(1, engine.pauseCalls.size)
        viewModel.close()
    }
}

@RunWith(RobolectricTestRunner::class)
class TvPlaybackBackgroundStateTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun pendingHlsGateway(): FakeTvGateway {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = { sampleTvPlaybackState(positionSeconds = 30.0) }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl =
                "/api/v1/hls/session-${gateway.startHlsRequests.size}/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 120.0,
                startSeconds = request.startSeconds ?: 0.0
            )
        }
        return gateway
    }

    private suspend fun prepareReadyHls(
        viewModel: TvPlaybackViewModel,
        engine: FakeTvPlaybackEngine
    ) {
        viewModel.load("item-1", "Arrival")
        awaitTvCondition { engine.prepares.size == 1 }
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
    }

    @Test
    fun `background during initial loading preserves saved resume anchor`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val gateway = FakeTvGateway()
        gateway.playbackStateHandler = { sampleTvPlaybackState(positionSeconds = 30.0) }
        gateway.technicalInfoHandler = {
            calls += 1
            if (calls == 1) {
                started.complete(Unit)
                release.await()
            }
            sampleTvTechnicalInfo()
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "Arrival")
        assertTrue(started.isCompleted)
        viewModel.onBackground()
        assertEquals(TvPlaybackUiPhase.Loading, viewModel.uiState.value.phase)
        release.complete(Unit)
        awaitTvCondition { calls == 1 }
        assertTrue(gateway.updateRequests.isEmpty())

        viewModel.onForeground()
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(30_000L, engine.prepares.single().startPositionMs)
        assertTrue(engine.prepares.single().playWhenReady)
        assertTrue(gateway.updateRequests.isEmpty())
        viewModel.close()
    }

    @Test
    fun `background during hls startup preserves chosen resume anchor`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val gateway = pendingHlsGateway()
        gateway.hlsPlaylistStatusHandler = {
            calls += 1
            if (calls == 1) {
                started.complete(Unit)
                release.await()
            }
            200
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = testTvPlaybackTiming().copy(hlsPlaylistTimeoutMs = 5_000L)
        )

        viewModel.load("item-1", "HLS")
        assertTrue(started.isCompleted)
        viewModel.onBackground()
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("session-1", gateway.endHlsRequests.single().first)
        assertEquals(TvPlaybackUiPhase.Loading, viewModel.uiState.value.phase)
        release.complete(Unit)

        viewModel.onForeground()
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals(30.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertTrue(engine.prepares.single().playWhenReady)
        viewModel.close()
    }

    @Test
    fun `paused playback background and foreground restores paused without autoplay`() = runTest {
        val gateway = pendingHlsGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        prepareReadyHls(viewModel, engine)
        engine.positionMs = 5_000L
        viewModel.togglePlayPause()
        awaitTvCondition { engine.pauseCalls.size == 1 }
        assertFalse(viewModel.uiState.value.isPlaying)

        viewModel.onBackground()
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals(TvPlaybackUiPhase.Loading, viewModel.uiState.value.phase)

        viewModel.onForeground()
        awaitTvCondition { engine.prepares.size == 2 }
        assertEquals(35.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertFalse(engine.prepares.last().playWhenReady)
        engine.positionMs = 0L
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState {
            it.phase == TvPlaybackUiPhase.Ready && it.positionMs == 35_000L
        }
        assertFalse(viewModel.uiState.value.isPlaying)
        assertTrue(engine.playCalls.isEmpty())
        viewModel.close()
    }

    @Test
    fun `failed playback stays failed across background and foreground without silent retry`() =
        runTest {
            val gateway = pendingHlsGateway()
            val engine = FakeTvPlaybackEngine()
            val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
            prepareReadyHls(viewModel, engine)
            engine.positionMs = 5_000L
            engine.emit(TvPlaybackEngineEvent.Failed(statusCode = 500))
            val failed = viewModel.uiState.awaitTvState {
                it.phase is TvPlaybackUiPhase.Failed
            }
            val message = (failed.phase as TvPlaybackUiPhase.Failed).message
            assertEquals(context.getString(R.string.tvPlayback_errorMessage), message)
            assertEquals(35_000L, failed.positionMs)
            awaitTvCondition { gateway.endHlsRequests.size == 1 }
            val prepares = engine.prepares.size
            val hlsStarts = gateway.startHlsRequests.size

            viewModel.onBackground()
            assertEquals(
                message,
                (viewModel.uiState.value.phase as TvPlaybackUiPhase.Failed).message
            )
            assertEquals(35_000L, viewModel.uiState.value.positionMs)
            viewModel.onForeground()
            composeRuleAssertNoRetry(viewModel, message)
            assertEquals(prepares, engine.prepares.size)
            assertEquals(hlsStarts, gateway.startHlsRequests.size)

            viewModel.retry()
            awaitTvCondition { engine.prepares.size == prepares + 1 }
            assertEquals(35.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
            viewModel.close()
        }

    @Test
    fun `ended playback stays ended across background and foreground and replay restarts`() =
        runTest {
            val gateway = pendingHlsGateway()
            val engine = FakeTvPlaybackEngine()
            val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
            prepareReadyHls(viewModel, engine)
            engine.emit(TvPlaybackEngineEvent.Ended)
            viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ended }
            awaitTvCondition { gateway.endHlsRequests.size == 1 }
            val prepares = engine.prepares.size
            val hlsStarts = gateway.startHlsRequests.size

            viewModel.onBackground()
            assertEquals(TvPlaybackUiPhase.Ended, viewModel.uiState.value.phase)
            viewModel.onForeground()
            assertEquals(TvPlaybackUiPhase.Ended, viewModel.uiState.value.phase)
            assertEquals(prepares, engine.prepares.size)
            assertEquals(hlsStarts, gateway.startHlsRequests.size)

            viewModel.replay()
            awaitTvCondition { engine.prepares.size == prepares + 1 }
            assertEquals(0.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
            assertTrue(engine.prepares.last().playWhenReady)
            viewModel.close()
        }

    @Test
    fun `active ready hls background saves absolute anchor and foreground resumes there`() =
        runTest {
            val gateway = pendingHlsGateway()
            val engine = FakeTvPlaybackEngine()
            val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
            prepareReadyHls(viewModel, engine)
            engine.positionMs = 5_000L

            viewModel.onBackground()
            awaitTvCondition { gateway.updateRequests.isNotEmpty() }
            assertEquals(35.0, gateway.updateRequests.last().second.positionSeconds, 0.001)
            awaitTvCondition { gateway.endHlsRequests.size == 1 }

            viewModel.onForeground()
            awaitTvCondition { engine.prepares.size == 2 }
            assertEquals(35.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
            assertTrue(engine.prepares.last().playWhenReady)
            viewModel.close()
        }

    private fun composeRuleAssertNoRetry(viewModel: TvPlaybackViewModel, message: String) {
        val phase = viewModel.uiState.value.phase
        assertTrue(phase is TvPlaybackUiPhase.Failed)
        assertEquals(message, (phase as TvPlaybackUiPhase.Failed).message)
        assertEquals(35_000L, viewModel.uiState.value.positionMs)
    }
}

@RunWith(RobolectricTestRunner::class)
class TvPlaybackHlsHardeningTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `mismatched saved playback state item id is ignored`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo() }
        gateway.playbackStateHandler = {
            sampleTvPlaybackState(
                itemId = "other-item",
                positionSeconds = 50.0,
                durationSeconds = 100.0
            )
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Arrival")
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(0L, engine.prepares.single().startPositionMs)
        assertEquals(DirectRequestCall("item-1", null), gateway.directRequests.single())
        viewModel.close()
    }

    @Test
    fun `forward seek reanchors using seekable end and keeps play intent`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = {
            sampleTvPlaybackState(positionSeconds = 100.0, durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl =
                "/api/v1/hls/session-${gateway.startHlsRequests.size}/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0
            )
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(100.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }

        engine.seekableEnd = 20_000L
        viewModel.seekTo(200_000L)
        awaitTvCondition { engine.prepares.size == 2 }
        assertEquals(200.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertTrue(engine.prepares.last().playWhenReady)
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("session-1", gateway.endHlsRequests.single().first)
        assertEquals(200_000L, viewModel.uiState.value.positionMs)

        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
        viewModel.togglePlayPause()
        awaitTvCondition { engine.pauseCalls.size == 1 }
        engine.seekableEnd = 10_000L
        viewModel.seekTo(250_000L)
        awaitTvCondition { engine.prepares.size == 3 }
        assertFalse(engine.prepares.last().playWhenReady)
        assertEquals(250.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        awaitTvCondition { gateway.endHlsRequests.size == 2 }
        viewModel.close()
    }

    @Test
    fun `503 start retry exhaustion maps localized failure without raw server text`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = {
            throw MarinerError.Server(503, "busy raw prose", "busy")
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        val message = (failed.phase as TvPlaybackUiPhase.Failed).message
        assertEquals(context.getString(R.string.tvErrors_requestFailed), message)
        assertFalse(message.contains("busy raw prose"))
        assertEquals(3, gateway.startHlsRequests.size)
        assertTrue(gateway.hlsStatusRequests.isEmpty())
        assertTrue(engine.prepares.isEmpty())
        viewModel.close()
    }

    @Test
    fun `unexpected playlist status fails and ends the started session`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.hlsPlaylistStatusHandler = { 500 }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            (failed.phase as TvPlaybackUiPhase.Failed).message
        )
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().first)
        assertTrue(engine.prepares.isEmpty())
        viewModel.close()
    }

    @Test
    fun `malformed master playlist url fails safely and deletes started session`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = {
            HlsSessionResponse(
                sessionId = "bad-url-session",
                masterPlaylistUrl = "https://evil.example.com/api/v1/hls/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 100.0,
                startSeconds = 0.0
            )
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        val message = (failed.phase as TvPlaybackUiPhase.Failed).message
        assertEquals(context.getString(R.string.tvErrors_requestFailed), message)
        assertFalse(message.contains("evil"))
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("bad-url-session", gateway.endHlsRequests.single().first)
        assertTrue(gateway.hlsStatusRequests.isEmpty())
        assertTrue(engine.prepares.isEmpty())
        viewModel.close()
    }

    @Test
    fun `malformed media request failure ends session without raw error`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        gateway.hlsMediaRequestHandler = {
            throw IllegalArgumentException("malformed raw url detail")
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        val message = (failed.phase as TvPlaybackUiPhase.Failed).message
        assertEquals(context.getString(R.string.tvErrors_requestFailed), message)
        assertFalse(message.contains("malformed raw"))
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().first)
        assertTrue(engine.prepares.isEmpty())
        viewModel.close()
    }

    @Test
    fun `invalid hls response fields reject and clean up valid sessions`() = runTest {
        val invalidSessions = listOf(
            HlsSessionResponse(
                sessionId = " ",
                masterPlaylistUrl = "/api/v1/hls/session-1/master.m3u8",
                durationSeconds = 100.0,
                startSeconds = 0.0
            ),
            HlsSessionResponse(
                sessionId = "session-bad-url",
                masterPlaylistUrl = "javascript:alert(1)",
                durationSeconds = 100.0,
                startSeconds = 0.0
            ),
            HlsSessionResponse(
                sessionId = "session-bad-path",
                masterPlaylistUrl = "/api/../hls/master.m3u8",
                durationSeconds = 100.0,
                startSeconds = 0.0
            ),
            HlsSessionResponse(
                sessionId = "session-bad-start",
                masterPlaylistUrl = "/api/v1/hls/session/master.m3u8",
                durationSeconds = 100.0,
                startSeconds = Double.NaN
            ),
            HlsSessionResponse(
                sessionId = "session-bad-duration",
                masterPlaylistUrl = "/api/v1/hls/session/master.m3u8",
                durationSeconds = -1.0,
                startSeconds = 0.0
            ),
            HlsSessionResponse(
                sessionId = "session-infinite",
                masterPlaylistUrl = "/api/v1/hls/session/master.m3u8",
                durationSeconds = Double.POSITIVE_INFINITY,
                startSeconds = 0.0
            )
        )
        invalidSessions.forEach { response ->
            val gateway = FakeTvGateway()
            gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
            gateway.startHlsHandler = { response }
            val engine = FakeTvPlaybackEngine()
            val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
            viewModel.load("item-1", "Adaptive")
            val failed = viewModel.uiState.awaitTvState {
                it.phase is TvPlaybackUiPhase.Failed
            }
            assertEquals(
                context.getString(R.string.tvErrors_requestFailed),
                (failed.phase as TvPlaybackUiPhase.Failed).message
            )
            if (response.sessionId.isNotBlank()) {
                awaitTvCondition { gateway.endHlsRequests.size == 1 }
                assertEquals(response.sessionId, gateway.endHlsRequests.single().first)
            } else {
                assertTrue(gateway.endHlsRequests.isEmpty())
            }
            assertTrue(gateway.hlsStatusRequests.isEmpty())
            assertTrue(engine.prepares.isEmpty())
            viewModel.close()
        }
    }

    @Test
    fun `reanchor with zero session duration preserves known duration progress and completion`() =
        runTest {
            val gateway = FakeTvGateway()
            gateway.technicalInfoHandler = {
                sampleTvTechnicalInfo(probeState = "pending", durationSeconds = 300.0)
            }
            gateway.startHlsHandler = { request ->
                val newSession = gateway.startHlsRequests.size > 1
                HlsSessionResponse(
                    sessionId = "session-${gateway.startHlsRequests.size}",
                    masterPlaylistUrl =
                    "/api/v1/hls/session-${gateway.startHlsRequests.size}/master.m3u8",
                    activeTiers = listOf("720p"),
                    durationSeconds = if (newSession) 0.0 else 300.0,
                    startSeconds = request.startSeconds ?: 0.0
                )
            }
            val engine = FakeTvPlaybackEngine()
            val ticker = FakeTvPlaybackTicker()
            val viewModel = createTvPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine,
                ticker = ticker
            )
            viewModel.load("item-1", "Adaptive")
            awaitTvCondition { engine.prepares.size == 1 }
            engine.emit(TvPlaybackEngineEvent.Ready)
            viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
            assertEquals(300_000L, viewModel.uiState.value.durationMs)

            viewModel.seekTo(200_000L)
            awaitTvCondition { engine.prepares.size == 2 }
            awaitTvCondition { gateway.updateRequests.isNotEmpty() }
            engine.emit(TvPlaybackEngineEvent.Ready)
            val reanchored = viewModel.uiState.awaitTvState {
                it.phase == TvPlaybackUiPhase.Ready && it.positionMs == 200_000L
            }
            assertEquals(300_000L, reanchored.durationMs)

            gateway.updateRequests.clear()
            engine.positionMs = 5_000L
            ticker.tick()
            awaitTvCondition { gateway.updateRequests.size == 1 }
            assertEquals(205.0, gateway.updateRequests.single().second.positionSeconds, 0.001)
            assertEquals(300.0, gateway.updateRequests.single().second.durationSeconds, 0.001)

            gateway.updateRequests.clear()
            engine.emit(TvPlaybackEngineEvent.Ended)
            viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ended }
            awaitTvCondition { gateway.updateRequests.isNotEmpty() }
            val completion = gateway.updateRequests.last().second
            assertEquals(300.0, completion.positionSeconds, 0.001)
            assertEquals(300.0, completion.durationSeconds, 0.001)
            viewModel.close()
        }

    @Test
    fun `reanchor rejects invalid session duration and preserves retry anchor`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = {
            sampleTvTechnicalInfo(probeState = "pending", durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            val newSession = gateway.startHlsRequests.size > 1
            HlsSessionResponse(
                sessionId = "session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl =
                "/api/v1/hls/session-${gateway.startHlsRequests.size}/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = if (newSession) Double.NaN else 300.0,
                startSeconds = request.startSeconds ?: 0.0
            )
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        awaitTvCondition { engine.prepares.size == 1 }
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }

        viewModel.seekTo(200_000L)
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            (failed.phase as TvPlaybackUiPhase.Failed).message
        )
        assertEquals(200_000L, failed.positionMs)
        awaitTvCondition { gateway.endHlsRequests.isNotEmpty() }
        viewModel.close()
    }

    @Test
    fun `unsafe playback item id fails safely without contacting the gateway`() = runTest {
        val gateway = FakeTvGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("../", "Unsafe")
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            (failed.phase as TvPlaybackUiPhase.Failed).message
        )
        assertTrue(gateway.technicalInfoRequests.isEmpty())
        assertTrue(gateway.playbackStateRequests.isEmpty())
        assertTrue(engine.prepares.isEmpty())
        viewModel.close()
    }
}
