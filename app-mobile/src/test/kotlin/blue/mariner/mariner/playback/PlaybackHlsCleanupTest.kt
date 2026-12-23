package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackHlsCleanupTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun sequentialClientIds(): PlaybackClientSessionIdProvider {
        var next = 0
        return PlaybackClientSessionIdProvider { "client-${++next}" }
    }

    private fun hlsResponse(
        request: HlsStartRequest,
        sessionId: String,
        masterUrl: String = "/api/v1/hls/$sessionId/master.m3u8"
    ): HlsSessionResponse = HlsSessionResponse(
        sessionId = sessionId,
        masterPlaylistUrl = masterUrl,
        activeTiers = listOf("720p"),
        durationSeconds = 100.0,
        startSeconds = request.startSeconds ?: 0.0,
        deliveredMode = "sdr_tone_mapped"
    )

    private fun hlsGateway(): FakePlaybackGateway = FakePlaybackGateway().apply {
        technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        playbackStateHandler = { samplePlaybackState(positionSeconds = 10.0) }
    }

    @Test
    fun `late start A after replacement B ready leaves B active until close`() = runTest {
        val gateway = hlsGateway()
        val startAEntered = CompletableDeferred<Unit>()
        val releaseA = CompletableDeferred<Unit>()
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            if (calls == 1) {
                startAEntered.complete(Unit)
                releaseA.await()
                hlsResponse(request, sessionId = "session-A")
            } else {
                hlsResponse(request, sessionId = "session-B")
            }
        }
        val lateCleanupFinished = CompletableDeferred<Unit>()
        gateway.endHlsHandler = { _, _ -> lateCleanupFinished.complete(Unit) }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds()
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { startAEntered.isCompleted }

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)

        releaseA.complete(Unit)
        awaitCondition { lateCleanupFinished.isCompleted }

        assertEquals("session-A", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(1, engine.prepares.size)
        assertTrue(engine.prepares.single().request.source.url.contains("session-B"))
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals("item-2", viewModel.uiState.value.itemId)
        assertEquals(0, engine.releaseCount)

        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("session-B", gateway.endHlsRequests.last().sessionId)
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `same server session id late start cleanup keeps B reader owned until close`() = runTest {
        val gateway = hlsGateway()
        val readers = SharedSessionReaders()
        val startAEntered = CompletableDeferred<Unit>()
        val releaseA = CompletableDeferred<Unit>()
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            val clientId = request.clientSessionId.orEmpty()
            if (calls == 1) {
                startAEntered.complete(Unit)
                releaseA.await()
            }
            readers.attach("shared-session", clientId)
            hlsResponse(request, sessionId = "shared-session")
        }
        val finalDetachEntered = CompletableDeferred<Unit>()
        val releaseFinalDetach = CompletableDeferred<Unit>()
        val finalDetachFinished = CompletableDeferred<Unit>()
        gateway.endHlsHandler = { sessionId, clientSessionId ->
            val clientId = clientSessionId.orEmpty()
            if (clientId == "client-2") {
                finalDetachEntered.complete(Unit)
                releaseFinalDetach.await()
            }
            readers.detach(sessionId, clientId)
            if (clientId == "client-2") finalDetachFinished.complete(Unit)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds()
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { startAEntered.isCompleted }

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(setOf("client-2"), readers.snapshot("shared-session"))

        releaseA.complete(Unit)
        awaitCondition {
            gateway.endHlsRequests.size == 1 &&
                readers.snapshot("shared-session") == setOf("client-2")
        }

        assertEquals("shared-session", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(setOf("client-2"), readers.snapshot("shared-session"))
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)

        viewModel.close()
        awaitCondition { finalDetachEntered.isCompleted }
        try {
            assertEquals(2, gateway.endHlsRequests.size)
            assertEquals(setOf("client-2"), readers.snapshot("shared-session"))
        } finally {
            releaseFinalDetach.complete(Unit)
        }
        awaitCondition { finalDetachFinished.isCompleted }

        assertEquals("shared-session", gateway.endHlsRequests.last().sessionId)
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
        assertTrue(readers.snapshot("shared-session").isEmpty())
    }

    @Test
    fun `delayed delete for old reader does not detach same id replacement reader`() = runTest {
        val gateway = hlsGateway()
        val readers = SharedSessionReaders()
        gateway.startHlsHandler = { request ->
            readers.attach("shared-session", request.clientSessionId.orEmpty())
            hlsResponse(request, sessionId = "shared-session")
        }
        val deleteStarted = CompletableDeferred<Unit>()
        val deleteGate = CompletableDeferred<Unit>()
        val deleteFinished = CompletableDeferred<Unit>()
        val finalDetachEntered = CompletableDeferred<Unit>()
        val releaseFinalDetach = CompletableDeferred<Unit>()
        val finalDetachFinished = CompletableDeferred<Unit>()
        gateway.endHlsHandler = { sessionId, clientSessionId ->
            val clientId = clientSessionId.orEmpty()
            if (clientId == "client-1") {
                deleteStarted.complete(Unit)
                deleteGate.await()
            } else if (clientId == "client-2") {
                finalDetachEntered.complete(Unit)
                releaseFinalDetach.await()
            }
            readers.detach(sessionId, clientId)
            if (clientId == "client-1") deleteFinished.complete(Unit)
            if (clientId == "client-2") finalDetachFinished.complete(Unit)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds()
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.onBackground()
        awaitCondition { deleteStarted.isCompleted }
        assertEquals(setOf("client-1"), readers.snapshot("shared-session"))
        viewModel.onForeground()
        viewModel.togglePlayPause()
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(setOf("client-1", "client-2"), readers.snapshot("shared-session"))
        assertTrue(viewModel.uiState.value.isPlaying)

        deleteGate.complete(Unit)
        awaitCondition { deleteFinished.isCompleted }
        assertEquals(setOf("client-2"), readers.snapshot("shared-session"))
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        assertEquals(0, engine.playCalls)
        assertEquals("client-1", gateway.endHlsRequests.single().clientSessionId)

        viewModel.close()
        awaitCondition { finalDetachEntered.isCompleted }
        try {
            assertEquals(2, gateway.endHlsRequests.size)
            assertEquals(setOf("client-2"), readers.snapshot("shared-session"))
        } finally {
            releaseFinalDetach.complete(Unit)
        }
        awaitCondition { finalDetachFinished.isCompleted }
        assertEquals("shared-session", gateway.endHlsRequests.last().sessionId)
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
        assertTrue(readers.snapshot("shared-session").isEmpty())
    }

    @Test
    fun `superseded playlist wait cancellation does not end replacement B`() = runTest {
        val gateway = hlsGateway()
        val playlistStarted = CompletableDeferred<Unit>()
        val playlistGate = CompletableDeferred<Unit>()
        val playlistReturned = CompletableDeferred<Unit>()
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            hlsResponse(request, sessionId = "session-$calls")
        }
        gateway.hlsPlaylistStatusHandler = { url ->
            if (url.contains("session-1")) {
                playlistStarted.complete(Unit)
                withContext(NonCancellable) { playlistGate.await() }
                playlistReturned.complete(Unit)
                404
            } else {
                200
            }
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds()
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { playlistStarted.isCompleted }

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals("session-1", gateway.endHlsRequests.single().sessionId)

        playlistGate.complete(Unit)
        awaitCondition { playlistReturned.isCompleted }

        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals("client-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(1, engine.prepares.size)
        assertTrue(engine.prepares.single().request.source.url.contains("session-2"))
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals("item-2", viewModel.uiState.value.itemId)

        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("session-2", gateway.endHlsRequests.last().sessionId)
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `superseded start failure after replacement B ready leaves B untouched`() = runTest {
        val gateway = hlsGateway()
        val startAEntered = CompletableDeferred<Unit>()
        val releaseA = CompletableDeferred<Unit>()
        val failureReturned = CompletableDeferred<Unit>()
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            if (calls == 1) {
                startAEntered.complete(Unit)
                releaseA.await()
                failureReturned.complete(Unit)
                throw MarinerError.Server(500)
            } else {
                hlsResponse(request, sessionId = "session-B")
            }
        }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds()
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { startAEntered.isCompleted }

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        releaseA.complete(Unit)
        awaitCondition { failureReturned.isCompleted }

        assertTrue(gateway.endHlsRequests.isEmpty())
        assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals("item-2", viewModel.uiState.value.itemId)
        assertEquals(0, session.unauthorizedCalls)
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("session-B", gateway.endHlsRequests.single().sessionId)
    }

    @Test
    fun `absent hls owner fails start without an unfenced cleanup`() = runTest {
        val gateway = hlsGateway()
        gateway.hlsOwnerProvider = { null }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { session.unauthorizedCalls == 1 && gateway.endHlsRequests.isEmpty() }
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }

        assertTrue(gateway.startHlsRequests.isEmpty())
        assertTrue(gateway.endHlsRequests.isEmpty())
        assertTrue(gateway.hlsOwnerAcquisitions.isEmpty())
        assertTrue(engine.prepares.isEmpty())
        viewModel.close()
    }

    @Test
    fun `hls cleanup uses the owner captured at start while that owner is current`() = runTest {
        val gateway = hlsGateway()
        gateway.hlsOwnerProvider = { "owner-A" }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 1 }

        assertEquals("owner-A", gateway.endHlsRequests.single().owner)
        assertEquals(listOf("owner-A"), gateway.hlsOwnerAcquisitions)
    }

    @Test
    fun `hls cleanup is skipped when the owner changes after start`() = runTest {
        val gateway = hlsGateway()
        var owner = "owner-A"
        gateway.hlsOwnerProvider = { owner }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        owner = "owner-B"
        viewModel.close()
        awaitCondition { gateway.rejectedHlsCleanups.size == 1 }

        assertTrue(gateway.endHlsRequests.isEmpty())
        assertEquals("owner-A", gateway.rejectedHlsCleanups.single().owner)
        assertEquals(listOf("owner-A"), gateway.hlsOwnerAcquisitions)
    }

    @Test
    fun `terminal dispose cancels in flight start request without preparing`() = runTest {
        val gateway = hlsGateway()
        val startEntered = CompletableDeferred<Unit>()
        val startCancelled = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        gateway.startHlsHandler = { request ->
            startEntered.complete(Unit)
            try {
                never.await()
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                startCancelled.complete(Unit)
                throw cancellation
            }
            hlsResponse(request, sessionId = "late")
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 10_000L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds(),
            timing = timing
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { startEntered.isCompleted }

        mainDispatcherRule.clearPlaybackViewModel(viewModel)
        awaitCondition { startCancelled.isCompleted }

        assertTrue(engine.prepares.isEmpty())
        assertTrue(gateway.endHlsRequests.isEmpty())
    }

    @Test
    fun `terminal dispose keeps final progress and active delete alive`() = runTest {
        val gateway = hlsGateway()
        val deleteEntered = CompletableDeferred<Unit>()
        val releaseDelete = CompletableDeferred<Unit>()
        val deleteFinished = CompletableDeferred<Unit>()
        val updateEntered = CompletableDeferred<Unit>()
        val releaseUpdate = CompletableDeferred<Unit>()
        val updateFinished = CompletableDeferred<Unit>()
        gateway.endHlsHandler = { _, _ ->
            deleteEntered.complete(Unit)
            releaseDelete.await()
            deleteFinished.complete(Unit)
        }
        gateway.updateHandler = { itemId, request ->
            updateEntered.complete(Unit)
            releaseUpdate.await()
            updateFinished.complete(Unit)
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientIds()
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 42_000L

        mainDispatcherRule.clearPlaybackViewModel(viewModel)
        awaitCondition { deleteEntered.isCompleted && updateEntered.isCompleted }
        releaseDelete.complete(Unit)
        releaseUpdate.complete(Unit)
        awaitCondition { deleteFinished.isCompleted && updateFinished.isCompleted }

        assertEquals(1, engine.releaseCount)
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(52.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
    }

    @Test
    fun `immediate successful start is kept under a bounded timeout`() = runTest {
        val gateway = hlsGateway()
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 1_000L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }

        assertEquals(1, gateway.startHlsRequests.size)
        assertEquals(PlaybackUiPhase.Loading, viewModel.uiState.value.phase)
        assertTrue(gateway.endHlsRequests.isEmpty())
        viewModel.close()
    }

    @Test
    fun `hls start timeout bounds noncancellable wait and fails safely`() = runTest {
        val gateway = hlsGateway()
        val never = CompletableDeferred<Unit>()
        gateway.startHlsHandler = { request ->
            never.await()
            hlsResponse(request, sessionId = "never")
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 200L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )
        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }

        assertEquals(
            context.getString(R.string.errors_timeout),
            (failed.phase as PlaybackUiPhase.Failed).message
        )
        assertTrue(engine.prepares.isEmpty())
        assertTrue(gateway.endHlsRequests.isEmpty())
        viewModel.close()
    }
}

private class SharedSessionReaders {
    private val lock = Any()
    private val readers = mutableMapOf<String, MutableSet<String>>()

    fun snapshot(sessionId: String): Set<String> = synchronized(lock) {
        readers[sessionId]?.toSet().orEmpty()
    }

    fun attach(sessionId: String, clientSessionId: String) {
        synchronized(lock) {
            readers.getOrPut(sessionId) { mutableSetOf() }.add(clientSessionId)
        }
    }

    fun detach(sessionId: String, clientSessionId: String) {
        synchronized(lock) {
            val attached = readers[sessionId] ?: return
            attached.remove(clientSessionId)
            if (attached.isEmpty()) readers.remove(sessionId)
        }
    }
}
