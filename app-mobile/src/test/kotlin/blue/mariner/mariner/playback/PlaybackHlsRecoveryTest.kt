package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackHlsRecoveryTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /**
     * Deterministic model of the server's single transcode slot and
     * `(owner, client_session_id)` reader semantics.
     */
    private class SingleSlotServer {
        data class StartCall(
            val itemId: String,
            val startSeconds: Double?,
            val clientSessionId: String?,
            val sessionId: String?,
            val rejectedBusy: Boolean
        )

        private data class Session(
            val id: String,
            val shareKey: String,
            val readers: MutableSet<String>
        )

        private val lock = Any()
        private val sessions = LinkedHashMap<String, Session>()
        private var nextSession = 0
        private var activeSlot: String? = null
        val startCalls = Collections.synchronizedList(mutableListOf<StartCall>())

        fun start(request: HlsStartRequest): HlsSessionResponse = synchronized(lock) {
            val clientId = request.clientSessionId ?: "anonymous"
            val shareKey = listOf(
                request.itemId,
                request.startSeconds,
                request.subtitleTrackId,
                request.hdr
            ).joinToString("|")
            val iterator = sessions.values.iterator()
            while (iterator.hasNext()) {
                val session = iterator.next()
                if (session.shareKey != shareKey && session.readers.remove(clientId)) {
                    if (session.readers.isEmpty()) {
                        iterator.remove()
                        if (activeSlot == session.id) activeSlot = null
                    }
                }
            }
            val existing = sessions.values.firstOrNull { it.shareKey == shareKey }
            if (existing != null) {
                existing.readers += clientId
                startCalls += StartCall(
                    request.itemId,
                    request.startSeconds,
                    request.clientSessionId,
                    existing.id,
                    rejectedBusy = false
                )
                return response(request, existing.id)
            }
            if (activeSlot != null) {
                startCalls += StartCall(
                    request.itemId,
                    request.startSeconds,
                    request.clientSessionId,
                    sessionId = null,
                    rejectedBusy = true
                )
                throw MarinerError.Server(503)
            }
            val id = "session-${++nextSession}"
            sessions[id] = Session(id, shareKey, mutableSetOf(clientId))
            activeSlot = id
            startCalls += StartCall(
                request.itemId,
                request.startSeconds,
                request.clientSessionId,
                id,
                rejectedBusy = false
            )
            return response(request, id)
        }

        fun end(sessionId: String, clientSessionId: String?) = synchronized(lock) {
            val session = sessions[sessionId] ?: throw MarinerError.Server(404)
            session.readers.remove(clientSessionId.orEmpty())
            if (session.readers.isEmpty()) {
                sessions.remove(sessionId)
                if (activeSlot == sessionId) activeSlot = null
            }
        }

        fun readers(sessionId: String): Set<String> = synchronized(lock) {
            sessions[sessionId]?.readers?.toSet().orEmpty()
        }

        fun sessionIds(): Set<String> = synchronized(lock) { sessions.keys.toSet() }

        fun activeSlotSession(): String? = synchronized(lock) { activeSlot }

        private fun response(request: HlsStartRequest, sessionId: String): HlsSessionResponse =
            HlsSessionResponse(
                sessionId = sessionId,
                masterPlaylistUrl = "/api/v1/hls/$sessionId/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
    }

    private fun recoveryGateway(server: SingleSlotServer): FakePlaybackGateway =
        FakePlaybackGateway().apply {
            technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
            playbackStateHandler = {
                samplePlaybackState(positionSeconds = 10.0, durationSeconds = 300.0)
            }
            startHlsHandler = { request -> server.start(request) }
            endHlsHandler = { sessionId, clientSessionId ->
                server.end(sessionId, clientSessionId)
            }
        }

    private fun hlsPlan(): PlaybackPlan =
        PlaybackPlan(mode = PlaybackMode.Hls, reason = PlaybackReason.ProbePending)

    private fun hlsHarness(
        gateway: FakePlaybackGateway,
        scope: CoroutineScope,
        timing: PlaybackTiming = testPlaybackTiming
    ): Pair<PlaybackSessionResources, PlaybackHlsLauncher> {
        val resources = PlaybackSessionResources(
            engine = FakePlaybackEngine(),
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            cleanupScope = scope,
            timing = timing
        )
        val launcher = PlaybackHlsLauncher(
            gateway = gateway,
            timing = timing,
            resources = resources,
            requestScope = scope
        )
        return resources to launcher
    }

    private fun directResponse(request: HlsStartRequest, sessionId: String): HlsSessionResponse =
        HlsSessionResponse(
            sessionId = sessionId,
            masterPlaylistUrl = "/api/v1/hls/$sessionId/master.m3u8",
            activeTiers = listOf("720p"),
            durationSeconds = 300.0,
            startSeconds = request.startSeconds ?: 0.0,
            deliveredMode = "sdr_tone_mapped"
        )

    @Test
    fun `single slot failed delete reconciles on immediate reanchor`() = runTest {
        val server = SingleSlotServer()
        val gateway = recoveryGateway(server)
        var deleteFailures = 0
        gateway.endHlsHandler = { sessionId, clientSessionId ->
            if (clientSessionId == "client-1" && deleteFailures == 0) {
                deleteFailures += 1
                throw MarinerError.Server(500)
            }
            server.end(sessionId, clientSessionId)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-")
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals("session-1", server.activeSlotSession())
        assertEquals(setOf("client-1"), server.readers("session-1"))

        engine.seekableEndMs = 20_000L
        viewModel.seekTo(200_000L)
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.positionMs == 200_000L
        }
        awaitCondition {
            server.sessionIds() == setOf("session-2") &&
                server.readers("session-2") == setOf("client-2")
        }

        assertEquals("session-2", server.activeSlotSession())
        val preparedSession = engine.prepares.last().request.source.url
            .substringAfter("/hls/")
            .substringBefore("/")
        assertEquals("session-2", preparedSession)
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals("client-1", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(
            listOf("client-1", "client-2"),
            gateway.startHlsRequests.map { it.clientSessionId }
        )
        assertTrue(viewModel.uiState.value.isPlaying)

        viewModel.close()
        awaitCondition { server.sessionIds().isEmpty() }
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(null, server.activeSlotSession())
    }

    @Test
    fun `single slot failed delete reconciles on new item`() = runTest {
        val server = SingleSlotServer()
        val gateway = recoveryGateway(server)
        var failures = 0
        gateway.endHlsHandler = { sessionId, clientSessionId ->
            if (failures == 0) {
                failures += 1
                throw MarinerError.Server(500)
            }
            server.end(sessionId, clientSessionId)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-")
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.itemId == "item-2"
        }
        awaitCondition {
            server.sessionIds() == setOf("session-2") &&
                server.readers("session-2") == setOf("client-2")
        }

        assertTrue(engine.prepares.last().request.source.url.contains("/hls/session-2/"))
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals("client-1", gateway.endHlsRequests.last().clientSessionId)
        viewModel.close()
        awaitCondition { server.sessionIds().isEmpty() }
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `start timeout after creation reconciles unknown start and late response`() = runTest {
        val server = SingleSlotServer()
        val gateway = recoveryGateway(server)
        val created = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val lateReturned = CompletableDeferred<Unit>()
        var first = true
        gateway.startHlsHandler = { request ->
            if (first) {
                first = false
                val response = server.start(request)
                created.complete(Unit)
                releaseFirst.await()
                lateReturned.complete(Unit)
                response
            } else {
                server.start(request)
            }
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 150L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            timing = timing
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { created.isCompleted }
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals("session-1", server.activeSlotSession())

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.itemId == "item-2"
        }
        awaitCondition {
            server.sessionIds() == setOf("session-2") &&
                server.readers("session-2") == setOf("client-2")
        }

        releaseFirst.complete(Unit)
        awaitCondition { lateReturned.isCompleted }
        awaitCondition { gateway.endHlsRequests.any { it.sessionId == "session-1" } }
        assertTrue(server.sessionIds() == setOf("session-2"))
        assertEquals(setOf("client-2"), server.readers("session-2"))
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        viewModel.close()
        awaitCondition { server.sessionIds().isEmpty() }
    }

    @Test
    fun `late start response on reused session id does not detach replacement`() = runTest {
        val server = SingleSlotServer()
        val gateway = recoveryGateway(server)
        val created = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var first = true
        gateway.startHlsHandler = { request ->
            if (first) {
                first = false
                val response = server.start(request)
                created.complete(Unit)
                releaseFirst.await()
                response
            } else {
                server.start(request)
            }
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 150L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            timing = timing
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { created.isCompleted }
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }

        viewModel.retry()
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        awaitCondition { server.readers("session-1") == setOf("client-2") }
        assertEquals(setOf("session-1"), server.sessionIds())
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        val oldDeletesBeforeLate = gateway.endHlsRequests.count {
            it.sessionId == "session-1" && it.clientSessionId == "client-1"
        }

        releaseFirst.complete(Unit)
        awaitCondition {
            gateway.endHlsRequests.count {
                it.sessionId == "session-1" && it.clientSessionId == "client-1"
            } > oldDeletesBeforeLate
        }
        assertEquals(setOf("session-1"), server.sessionIds())
        assertEquals(setOf("client-2"), server.readers("session-1"))
        assertTrue(viewModel.uiState.value.isPlaying)
        viewModel.close()
        awaitCondition { server.sessionIds().isEmpty() }
    }

    @Test
    fun `late original start after reconciliation keeps temporary reader cleanup`() = runTest {
        val server = SingleSlotServer()
        val gateway = recoveryGateway(server)
        val firstCreated = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val freshGated = CompletableDeferred<Unit>()
        val releaseFresh = CompletableDeferred<Unit>()
        val startIndex = AtomicInteger(0)
        gateway.startHlsHandler = { request ->
            when (startIndex.incrementAndGet()) {
                1 -> {
                    val response = server.start(request)
                    firstCreated.complete(Unit)
                    releaseFirst.await()
                    response
                }
                2 -> server.start(request)
                3 -> {
                    val response = server.start(request)
                    freshGated.complete(Unit)
                    releaseFresh.await()
                    response
                }
                else -> server.start(request)
            }
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 150L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            timing = timing
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { firstCreated.isCompleted }
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals("session-1", server.activeSlotSession())
        assertEquals(setOf("client-1"), server.readers("session-1"))

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { freshGated.isCompleted }
        assertEquals(setOf("client-1", "client-2"), server.readers("session-2"))

        releaseFirst.complete(Unit)
        awaitCondition {
            gateway.endHlsRequests.any {
                it.sessionId == "session-1" && it.clientSessionId == "client-1"
            }
        }
        assertEquals("session-2", server.activeSlotSession())
        assertEquals(setOf("client-1", "client-2"), server.readers("session-2"))

        releaseFresh.complete(Unit)
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.itemId == "item-2"
        }
        awaitCondition(timeoutMs = 2_000L) {
            gateway.endHlsRequests.any {
                it.sessionId == "session-2" && it.clientSessionId == "client-1"
            }
        }
        assertEquals(setOf("client-2"), server.readers("session-2"))

        viewModel.close()
        awaitCondition { server.sessionIds().isEmpty() }
        assertTrue(server.readers("session-2").isEmpty())
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `ambiguous delete timeout reconciles without detaching replacement on reused id`() =
        runTest {
            val server = SingleSlotServer()
            val gateway = recoveryGateway(server)
            val deleteStarted = CompletableDeferred<Unit>()
            val deleteCancelled = CompletableDeferred<Unit>()
            var deleteCalls = 0
            gateway.endHlsHandler = { sessionId, clientSessionId ->
                deleteCalls += 1
                if (deleteCalls == 1) {
                    deleteStarted.complete(Unit)
                    try {
                        CompletableDeferred<Unit>().await()
                    } catch (cancellation: kotlinx.coroutines.CancellationException) {
                        deleteCancelled.complete(Unit)
                        throw cancellation
                    }
                }
                if (deleteCalls == 2) throw MarinerError.Server(500)
                server.end(sessionId, clientSessionId)
            }
            val engine = FakePlaybackEngine()
            val timing = testPlaybackTiming.copy(
                hlsDeleteTimeoutMs = 100L,
                hlsStartRetryDelaysMs = listOf(150L, 150L)
            )
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine,
                clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
                timing = timing
            )
            viewModel.load("item-1", "Adaptive")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.positionMs = 0L

            viewModel.onBackground()
            awaitCondition { deleteStarted.isCompleted }
            awaitCondition { deleteCancelled.isCompleted }
            viewModel.onForeground()
            viewModel.togglePlayPause()
            awaitCondition { engine.prepares.size == 2 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready && it.positionMs == 10_000L
            }
            awaitCondition { server.readers("session-1") == setOf("client-2") }

            assertEquals(setOf("session-1"), server.sessionIds())
            assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
            // The timed-out request may still be processed by the server later; it
            // carries the old client id and must not detach the replacement reader.
            server.end("session-1", "client-1")
            assertEquals(setOf("session-1"), server.sessionIds())
            assertEquals(setOf("client-2"), server.readers("session-1"))
            assertTrue(viewModel.uiState.value.isPlaying)
            viewModel.close()
            awaitCondition { server.sessionIds().isEmpty() }
        }

    @Test
    fun `stale cleanup 401 is settled without recovery or replacement cleanup`() = runTest {
        val gateway = recoveryGateway(SingleSlotServer())
        gateway.startHlsHandler = { request ->
            val index = gateway.startHlsRequests.size
            HlsSessionResponse(
                sessionId = "session-$index",
                masterPlaylistUrl = "/api/v1/hls/session-$index/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        gateway.endHlsHandler = { _, clientSessionId ->
            if (clientSessionId == "client-1") throw MarinerError.Unauthorized()
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-")
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.itemId == "item-2"
        }
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals(listOf("client-1"), gateway.endHlsRequests.map { it.clientSessionId })
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `gated reconciliation abort cleans temporary reader before stale start`() = runTest {
        val server = SingleSlotServer()
        val gateway = recoveryGateway(server)
        val reconcileStarted = CompletableDeferred<Unit>()
        val releaseReconcile = CompletableDeferred<Unit>()
        var startCalls = 0
        gateway.startHlsHandler = { request ->
            startCalls += 1
            if (startCalls > 1) {
                reconcileStarted.complete(Unit)
                releaseReconcile.await()
            }
            server.start(request)
        }
        var deleteCalls = 0
        gateway.endHlsHandler = { sessionId, clientSessionId ->
            deleteCalls += 1
            if (deleteCalls <= 2) throw MarinerError.Server(500)
            server.end(sessionId, clientSessionId)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            timing = testPlaybackTiming
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.onBackground()
        awaitCondition { deleteCalls >= 1 }
        viewModel.onForeground()
        viewModel.togglePlayPause()
        awaitCondition { reconcileStarted.isCompleted }

        viewModel.close()
        releaseReconcile.complete(Unit)
        awaitCondition { deleteCalls >= 3 && server.sessionIds().isEmpty() }

        assertEquals(
            listOf("client-1", "client-1"),
            gateway.startHlsRequests.map { it.clientSessionId }
        )
        assertEquals(1, engine.prepares.size)
        assertTrue(server.sessionIds().isEmpty())
    }

    @Test
    fun `unknown starts do not recreate cleared evicted or newer pending tokens`() = runTest {
        val resources = PlaybackSessionResources(
            engine = FakePlaybackEngine(),
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            cleanupScope = this,
            timing = testPlaybackTiming
        )
        val clearedToken = resources.markStartInFlight("client-cleared")
        resources.clearPendingRecovery()
        resources.markStartUnknown("client-cleared", clearedToken)
        assertFalse(resources.isPendingTokenCurrent("client-cleared", clearedToken))

        val evictedToken = resources.markStartInFlight("client-evicted")
        repeat(4) { index -> resources.markStartInFlight("client-fill-$index") }
        assertFalse(resources.isPendingTokenCurrent("client-evicted", evictedToken))
        resources.markStartUnknown("client-evicted", evictedToken)
        assertTrue(
            resources.pendingForRecovery(includeInFlight = true)
                .none { it.clientSessionId == "client-evicted" }
        )

        val staleToken = resources.markStartInFlight("client-fenced")
        val freshToken = resources.markStartInFlight("client-fenced")
        resources.markStartUnknown("client-fenced", staleToken)
        assertTrue(resources.isPendingTokenCurrent("client-fenced", freshToken))
        assertFalse(resources.isPendingTokenCurrent("client-fenced", staleToken))
        val cleanup = PlaybackHlsCleanup { _, _ -> }
        resources.markLateStart("client-fenced", staleToken, "stale-session", cleanup)
        assertTrue(resources.isPendingTokenCurrent("client-fenced", freshToken))
    }

    @Test
    fun `overlapping start excludes claimed reconciliation even across busy retries`() = runTest {
        val gateway = FakePlaybackGateway()
        val reconcileEntered = CompletableDeferred<Unit>()
        val releaseReconcile = CompletableDeferred<Unit>()
        val oldStarts = AtomicInteger(0)
        gateway.startHlsHandler = { request ->
            when (request.clientSessionId) {
                "client-1" -> {
                    oldStarts.incrementAndGet()
                    reconcileEntered.complete(Unit)
                    releaseReconcile.await()
                    directResponse(request, "old-temp-session")
                }
                "client-3" -> {
                    val call = gateway.startHlsRequests.count {
                        it.clientSessionId == "client-3"
                    }
                    if (call == 1) throw MarinerError.Server(503)
                    directResponse(request, "fresh-session")
                }
                else -> directResponse(request, "unexpected-session")
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val timing = testPlaybackTiming.copy(hlsStartRetryDelaysMs = listOf(25L))
            val (resources, launcher) = hlsHarness(gateway, scope, timing)
            val oldToken = resources.markStartInFlight("client-1")
            resources.markStartUnknown("client-1", oldToken)
            val currentB = AtomicBoolean(true)
            val first = scope.async {
                try {
                    launcher.startSession(
                        itemId = "item-b",
                        startSeconds = 0.0,
                        clientSessionId = "client-2",
                        hlsPlan = hlsPlan(),
                        subtitleTrackId = null,
                        isCurrent = { currentB.get() }
                    )
                } catch (_: PlaybackAttemptException.Superseded) {
                    null
                }
            }
            awaitCondition { reconcileEntered.isCompleted }

            val second = scope.async {
                launcher.startSession(
                    itemId = "item-c",
                    startSeconds = 0.0,
                    clientSessionId = "client-3",
                    hlsPlan = hlsPlan(),
                    subtitleTrackId = null,
                    isCurrent = { true }
                )
            }
            awaitCondition {
                gateway.startHlsRequests.count { it.clientSessionId == "client-3" } == 2
            }
            assertEquals(1, oldStarts.get())
            assertEquals(
                listOf("client-1", "client-3", "client-3"),
                gateway.startHlsRequests.map { it.clientSessionId }
            )

            currentB.set(false)
            releaseReconcile.complete(Unit)
            assertNull(first.await())
            assertEquals("fresh-session", second.await().response.sessionId)
            awaitCondition {
                gateway.endHlsRequests.any {
                    it.sessionId == "old-temp-session" &&
                        it.clientSessionId == "client-1"
                }
            }
            assertTrue(
                gateway.startHlsRequests.none { it.clientSessionId == "client-2" }
            )
            awaitCondition {
                resources.pendingForRecovery(includeInFlight = true)
                    .none { it.clientSessionId == "client-1" }
            }
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `reconciliation budget bounds multiple pending entries`() = runTest {
        val gateway = FakePlaybackGateway()
        val oldHanging = CompletableDeferred<Unit>()
        gateway.startHlsHandler = { request ->
            when (request.clientSessionId) {
                "client-1" -> {
                    oldHanging.await()
                    directResponse(request, "late-old-session")
                }
                "fresh" -> directResponse(request, "fresh-session")
                else -> directResponse(request, "other-session")
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 120L)
            val (resources, launcher) = hlsHarness(gateway, scope, timing)
            val firstToken = resources.markStartInFlight("client-1")
            resources.markStartUnknown("client-1", firstToken)
            val secondToken = resources.markStartInFlight("client-2")
            resources.markStartUnknown("client-2", secondToken)

            val started = withContext(Dispatchers.Default) {
                withTimeout(2_000L) {
                    launcher.startSession(
                        itemId = "item-new",
                        startSeconds = 0.0,
                        clientSessionId = "fresh",
                        hlsPlan = hlsPlan(),
                        subtitleTrackId = null,
                        isCurrent = { true }
                    )
                }
            }
            assertEquals("fresh-session", started.response.sessionId)
            assertEquals(
                listOf("client-1", "fresh"),
                gateway.startHlsRequests.map { it.clientSessionId }
            )
            assertFalse(resources.isPendingTokenCurrent("client-1", firstToken))
            assertTrue(resources.isPendingTokenCurrent("client-2", secondToken))

            oldHanging.complete(Unit)
            awaitCondition {
                gateway.endHlsRequests.any {
                    it.sessionId == "late-old-session" &&
                        it.clientSessionId == "client-1"
                }
            }
            assertTrue(resources.isPendingTokenCurrent("client-2", secondToken))
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `late starts for cleared and evicted tokens clean with bounded retry`() = runTest {
        val gateway = FakePlaybackGateway()
        var clearedCalls = 0
        gateway.endHlsHandler = { _, _ ->
            clearedCalls += 1
            throw MarinerError.Server(500)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val resources = PlaybackSessionResources(
                engine = FakePlaybackEngine(),
                clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
                cleanupScope = scope,
                timing = testPlaybackTiming
            )
            val clearedToken = resources.markStartInFlight("client-cleared")
            resources.markStartUnknown("client-cleared", clearedToken)
            resources.clearPendingRecovery()
            resources.markLateStart(
                clientSessionId = "client-cleared",
                token = clearedToken,
                sessionId = "cleared-session",
                cleanup = PlaybackHlsCleanup { sessionId, clientSessionId ->
                    gateway.endHlsSession(sessionId, clientSessionId)
                }
            )
            awaitCondition { clearedCalls == 2 }
            withContext(Dispatchers.Default) { delay(50L) }
            assertEquals(2, clearedCalls)
            assertFalse(resources.isPendingTokenCurrent("client-cleared", clearedToken))
            assertTrue(
                resources.pendingForRecovery(includeInFlight = true)
                    .none { it.clientSessionId == "client-cleared" }
            )

            var evictedCalls = 0
            gateway.endHlsHandler = { _, _ ->
                evictedCalls += 1
                if (evictedCalls == 1) throw MarinerError.Server(500)
            }
            val evictedToken = resources.markStartInFlight("client-evicted")
            resources.markStartUnknown("client-evicted", evictedToken)
            repeat(4) { index -> resources.markStartInFlight("client-fill-$index") }
            resources.markLateStart(
                clientSessionId = "client-evicted",
                token = evictedToken,
                sessionId = "evicted-session",
                cleanup = PlaybackHlsCleanup { sessionId, clientSessionId ->
                    gateway.endHlsSession(sessionId, clientSessionId)
                }
            )
            awaitCondition { evictedCalls == 2 }
            assertFalse(resources.isPendingTokenCurrent("client-evicted", evictedToken))
            assertTrue(
                resources.pendingForRecovery(includeInFlight = true)
                    .none { it.clientSessionId == "client-evicted" }
            )
            assertEquals(
                2,
                gateway.endHlsRequests.count { it.clientSessionId == "client-evicted" }
            )
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `superseded start 401 after replacement is ready does not expire replacement`() = runTest {
        val gateway = recoveryGateway(SingleSlotServer())
        val server = SingleSlotServer()
        gateway.startHlsHandler = { request -> server.start(request) }
        gateway.endHlsHandler = { sessionId, clientSessionId ->
            server.end(sessionId, clientSessionId)
        }
        val startEntered = CompletableDeferred<Unit>()
        val releaseStart = CompletableDeferred<Unit>()
        var first = true
        gateway.startHlsHandler = { request ->
            if (first) {
                first = false
                startEntered.complete(Unit)
                releaseStart.await()
                throw MarinerError.Unauthorized()
            }
            server.start(request)
        }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine,
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-")
        )
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { startEntered.isCompleted }
        viewModel.load("item-2", "Adaptive B")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        releaseStart.complete(Unit)
        viewModel.load("item-3", "Adaptive C")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.itemId == "item-3"
        }
        assertEquals(0, session.unauthorizedCalls)
        assertEquals("client-3", gateway.startHlsRequests.last().clientSessionId)
        assertEquals(3, gateway.startHlsRequests.size)
        assertFalse(server.startCalls.any { it.clientSessionId == "client-1" })
        viewModel.close()
    }
}
