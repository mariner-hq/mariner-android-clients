package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

    /**
     * Deterministic model of the server's single transcode slot and
     * `(owner, client_session_id)` reader semantics.
     */
    private class SingleSlotServer {
        private data class Session(
            val id: String,
            val shareKey: String,
            val readers: MutableSet<String>
        )

        private val lock = Any()
        private val sessions = LinkedHashMap<String, Session>()
        private var nextSession = 0
        private var activeSlot: String? = null
        val startCalls = Collections.synchronizedList(mutableListOf<HlsStartRequest>())

        fun start(request: HlsStartRequest): HlsSessionResponse = synchronized(lock) {
            startCalls += request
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
                return hlsResponse(request, existing.id, durationSeconds = 300.0)
            }
            if (activeSlot != null) {
                throw MarinerError.Server(503)
            }
            val id = "session-${++nextSession}"
            sessions[id] = Session(id, shareKey, mutableSetOf(clientId))
            activeSlot = id
            return hlsResponse(request, id, durationSeconds = 300.0)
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
    }

    private val server = SingleSlotServer()
    private val engine = FakePlaybackEngine()
    private val gateway = hlsGateway(durationSeconds = 300.0).apply {
        startHlsHandler = server::start
        endHlsHandler = server::end
    }

    private suspend fun readyPlayer(
        title: String,
        timing: PlaybackTiming = testPlaybackTiming
    ): PlaybackViewModel {
        val player = mainDispatcherRule.readerViewModel(gateway, engine, timing = timing)
        player.load("item-1", title)
        player.readyFirstSource(engine)
        return player
    }

    private suspend fun PlaybackViewModel.readyItem(itemId: String, prepares: Int) {
        awaitCondition { engine.prepares.size == prepares }
        engine.emit(PlaybackEngineEvent.Ready)
        uiState.awaitState { it.phase == PlaybackUiPhase.Ready && it.itemId == itemId }
    }

    private suspend fun awaitReplacement() {
        awaitCondition {
            server.sessionIds() == setOf("session-2") &&
                server.readers("session-2") == setOf("client-2")
        }
    }

    private suspend fun PlaybackViewModel.closeAndAwaitCleanup() {
        close()
        awaitCondition { server.sessionIds().isEmpty() }
    }

    private fun failFirstDelete(forClient: String? = null) {
        var failed = false
        gateway.endHlsHandler = { sessionId, clientId ->
            if ((forClient == null || clientId == forClient) && !failed) {
                failed = true
                throw MarinerError.Server(500)
            }
            server.end(sessionId, clientId)
        }
    }

    private class StartGate {
        val created = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        suspend fun hold(response: HlsSessionResponse): HlsSessionResponse {
            created.complete(Unit)
            release.await()
            return response
        }
    }

    private fun timeoutPlayer(
        first: StartGate,
        fresh: StartGate? = null,
        lateReturned: CompletableDeferred<Unit>? = null
    ): PlaybackViewModel {
        val index = AtomicInteger()
        gateway.startHlsHandler = { request ->
            val call = index.incrementAndGet()
            val response = server.start(request)
            when {
                call == 1 -> first.hold(response).also { lateReturned?.complete(Unit) }
                call == 3 && fresh != null -> fresh.hold(response)
                else -> response
            }
        }
        val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 150L)
        return mainDispatcherRule.readerViewModel(gateway, engine, timing = timing)
    }

    private suspend fun PlaybackHlsLauncher.start(
        itemId: String,
        clientId: String,
        isCurrent: () -> Boolean = { true }
    ) = startSession(
        itemId = itemId,
        startSeconds = 0.0,
        clientSessionId = clientId,
        hlsPlan = PlaybackPlan(mode = PlaybackMode.Hls, reason = PlaybackReason.ProbePending),
        subtitleTrackId = null,
        isCurrent = isCurrent
    )

    private fun resources(scope: CoroutineScope, timing: PlaybackTiming = testPlaybackTiming) =
        PlaybackSessionResources(
            engine = FakePlaybackEngine(),
            clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-"),
            cleanupScope = scope,
            timing = timing
        )

    private fun hlsHarness(
        gateway: FakePlaybackGateway,
        scope: CoroutineScope,
        timing: PlaybackTiming
    ): Pair<PlaybackSessionResources, PlaybackHlsLauncher> {
        val resources = resources(scope, timing)
        val launcher = PlaybackHlsLauncher(
            gateway = gateway,
            timing = timing,
            resources = resources,
            requestScope = scope
        )
        return resources to launcher
    }

    private fun assertReaderReplaced() {
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals("client-1", gateway.endHlsRequests.last().clientSessionId)
    }

    private suspend fun withRecoveryScope(block: suspend (CoroutineScope) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            block(scope)
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    private fun PlaybackSessionResources.unknownStart(clientId: String): Long {
        val token = markStartInFlight(clientId)
        markStartUnknown(clientId, token)
        return token
    }

    @Test
    fun `single slot failed delete reconciles on immediate reanchor`() = runTest {
        failFirstDelete(forClient = "client-1")
        val viewModel = readyPlayer("Adaptive")
        assertEquals("session-1", server.activeSlotSession())
        assertEquals(setOf("client-1"), server.readers("session-1"))

        engine.seekableEndMs = 20_000L
        viewModel.seekTo(200_000L)
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.positionMs == 200_000L
        }
        awaitReplacement()

        assertEquals("session-2", server.activeSlotSession())
        val preparedSession = engine.prepares.last().request.source.url
            .substringAfter("/hls/")
            .substringBefore("/")
        assertEquals("session-2", preparedSession)
        assertReaderReplaced()
        assertEquals(
            listOf("client-1", "client-2"),
            gateway.startHlsRequests.map { it.clientSessionId }
        )
        assertTrue(viewModel.uiState.value.isPlaying)

        viewModel.closeAndAwaitCleanup()
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(null, server.activeSlotSession())
    }

    @Test
    fun `single slot failed delete reconciles on new item`() = runTest {
        failFirstDelete()
        val viewModel = readyPlayer("Adaptive A")

        viewModel.load("item-2", "Adaptive B")
        viewModel.readyItem("item-2", prepares = 2)
        awaitReplacement()

        assertTrue(engine.prepares.last().request.source.url.contains("/hls/session-2/"))
        assertReaderReplaced()
        viewModel.closeAndAwaitCleanup()
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `start timeout after creation reconciles unknown start and late response`() = runTest {
        val first = StartGate()
        val lateReturned = CompletableDeferred<Unit>()
        val viewModel = timeoutPlayer(first, lateReturned = lateReturned)
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { first.created.isCompleted }
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals("session-1", server.activeSlotSession())

        viewModel.load("item-2", "Adaptive B")
        viewModel.readyItem("item-2", prepares = 1)
        awaitReplacement()

        first.release.complete(Unit)
        awaitCondition { lateReturned.isCompleted }
        awaitCondition { gateway.endHlsRequests.any { it.sessionId == "session-1" } }
        assertTrue(server.sessionIds() == setOf("session-2"))
        assertEquals(setOf("client-2"), server.readers("session-2"))
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        viewModel.closeAndAwaitCleanup()
    }

    @Test
    fun `late start response on reused session id does not detach replacement`() = runTest {
        val first = StartGate()
        val viewModel = timeoutPlayer(first)
        val observer = Executor(Runnable::run).asCoroutineDispatcher()
        val retry = async(observer, start = CoroutineStart.UNDISPATCHED) {
            viewModel.uiState.first { it.phase is PlaybackUiPhase.Failed }
            // Hold the failure publisher until retry has prepared the replacement.
            runBlocking(Dispatchers.IO) {
                viewModel.retry()
                awaitCondition { engine.prepares.isNotEmpty() }
            }
        }
        viewModel.load("item-1", "Adaptive")
        awaitCondition { first.created.isCompleted }
        retry.await()
        viewModel.readyFirstSource(engine)
        assertEquals(listOf("client-1"), gateway.endHlsRequests.map { it.clientSessionId })
        assertEquals(0, engine.releaseCount)
        assertEquals(setOf("client-2"), server.readers("session-1"))
        assertEquals(setOf("session-1"), server.sessionIds())
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        val oldDeletesBeforeLate = gateway.endHlsRequests.count {
            it.sessionId == "session-1" && it.clientSessionId == "client-1"
        }

        first.release.complete(Unit)
        awaitCondition {
            gateway.endHlsRequests.count {
                it.sessionId == "session-1" && it.clientSessionId == "client-1"
            } > oldDeletesBeforeLate
        }
        assertEquals(setOf("session-1"), server.sessionIds())
        assertEquals(setOf("client-2"), server.readers("session-1"))
        assertTrue(viewModel.uiState.value.isPlaying)
        viewModel.closeAndAwaitCleanup()
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `late original start after reconciliation keeps temporary reader cleanup`() = runTest {
        val first = StartGate()
        val fresh = StartGate()
        val viewModel = timeoutPlayer(first, fresh)
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { first.created.isCompleted }
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals("session-1", server.activeSlotSession())
        assertEquals(setOf("client-1"), server.readers("session-1"))

        viewModel.load("item-2", "Adaptive B")
        awaitCondition { fresh.created.isCompleted }
        assertEquals(setOf("client-1", "client-2"), server.readers("session-2"))

        first.release.complete(Unit)
        awaitCondition {
            gateway.endHlsRequests.any {
                it.sessionId == "session-1" && it.clientSessionId == "client-1"
            }
        }
        assertEquals("session-2", server.activeSlotSession())
        assertEquals(setOf("client-1", "client-2"), server.readers("session-2"))

        fresh.release.complete(Unit)
        viewModel.readyItem("item-2", prepares = 1)
        awaitCondition(timeoutMs = 2_000L) {
            gateway.endHlsRequests.any {
                it.sessionId == "session-2" && it.clientSessionId == "client-1"
            }
        }
        assertEquals(setOf("client-2"), server.readers("session-2"))

        viewModel.closeAndAwaitCleanup()
        assertTrue(server.readers("session-2").isEmpty())
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `ambiguous delete timeout reconciles without detaching replacement on reused id`() =
        runTest {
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
            val timing = testPlaybackTiming.copy(
                hlsDeleteTimeoutMs = 100L,
                hlsStartRetryDelaysMs = listOf(150L, 150L)
            )
            val viewModel = readyPlayer("Adaptive", timing = timing)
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
            viewModel.closeAndAwaitCleanup()
        }

    @Test
    fun `stale cleanup 401 is settled without recovery or replacement cleanup`() = runTest {
        gateway.startHlsHandler = { request ->
            val index = gateway.startHlsRequests.size
            hlsResponse(request, "session-$index", durationSeconds = 300.0)
        }
        gateway.endHlsHandler = { _, clientSessionId ->
            if (clientSessionId == "client-1") throw MarinerError.Unauthorized()
        }
        val viewModel = readyPlayer("Adaptive A")

        viewModel.load("item-2", "Adaptive B")
        viewModel.readyItem("item-2", prepares = 2)
        assertEquals("client-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals(listOf("client-1"), gateway.endHlsRequests.map { it.clientSessionId })
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("client-2", gateway.endHlsRequests.last().clientSessionId)
    }

    @Test
    fun `gated reconciliation abort cleans temporary reader before stale start`() = runTest {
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
        val viewModel = readyPlayer("Adaptive")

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
        val resources = resources(this)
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
        val stale = HlsReader("client-fenced", "stale-session", cleanup)
        resources.markLateStart(stale, staleToken)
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
                    hlsResponse(request, "old-temp-session", durationSeconds = 300.0)
                }
                "client-3" -> {
                    val call = gateway.startHlsRequests.count {
                        it.clientSessionId == "client-3"
                    }
                    if (call == 1) throw MarinerError.Server(503)
                    hlsResponse(request, "fresh-session", durationSeconds = 300.0)
                }
                else -> hlsResponse(request, "unexpected-session", durationSeconds = 300.0)
            }
        }
        withRecoveryScope { scope ->
            val timing = testPlaybackTiming.copy(hlsStartRetryDelaysMs = listOf(25L))
            val (resources, launcher) = hlsHarness(gateway, scope, timing)
            resources.unknownStart("client-1")
            val currentB = AtomicBoolean(true)
            val first = scope.async {
                try {
                    launcher.start("item-b", "client-2") { currentB.get() }
                } catch (_: PlaybackAttemptException.Superseded) {
                    null
                }
            }
            awaitCondition { reconcileEntered.isCompleted }

            val second = scope.async {
                launcher.start("item-c", "client-3")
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
                    hlsResponse(request, "late-old-session", durationSeconds = 300.0)
                }
                "fresh" -> hlsResponse(request, "fresh-session", durationSeconds = 300.0)
                else -> hlsResponse(request, "other-session", durationSeconds = 300.0)
            }
        }
        withRecoveryScope { scope ->
            val timing = testPlaybackTiming.copy(hlsStartTimeoutMs = 120L)
            val (resources, launcher) = hlsHarness(gateway, scope, timing)
            val firstToken = resources.unknownStart("client-1")
            val secondToken = resources.unknownStart("client-2")

            val started = withContext(Dispatchers.Default) {
                withTimeout(2_000L) {
                    launcher.start("item-new", "fresh")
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
        withRecoveryScope { scope ->
            val resources = resources(scope)
            val clearedToken = resources.unknownStart("client-cleared")
            resources.clearPendingRecovery()
            val cleanup = PlaybackHlsCleanup(gateway::endHlsSession)
            resources.markLateStart(
                HlsReader("client-cleared", "cleared-session", cleanup),
                clearedToken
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
            val evictedToken = resources.unknownStart("client-evicted")
            repeat(4) { index -> resources.markStartInFlight("client-fill-$index") }
            resources.markLateStart(
                HlsReader("client-evicted", "evicted-session", cleanup),
                evictedToken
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
        }
    }

    @Test
    fun `superseded start 401 after replacement is ready does not expire replacement`() = runTest {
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
        val viewModel = mainDispatcherRule.readerViewModel(gateway, engine, session)
        viewModel.load("item-1", "Adaptive A")
        awaitCondition { startEntered.isCompleted }
        viewModel.load("item-2", "Adaptive B")
        viewModel.readyFirstSource(engine)

        releaseStart.complete(Unit)
        viewModel.load("item-3", "Adaptive C")
        viewModel.readyItem("item-3", prepares = 2)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals("client-3", gateway.startHlsRequests.last().clientSessionId)
        assertEquals(3, gateway.startHlsRequests.size)
        assertFalse(server.startCalls.any { it.clientSessionId == "client-1" })
        viewModel.close()
    }
}
