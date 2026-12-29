package blue.mariner.mariner.realtime

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseFrame
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.events.ViewerEventName
import blue.mariner.mariner.core.playback.events.ViewerEventPolicy
import blue.mariner.mariner.core.playback.events.ViewerEventStreamSupervisor
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.events.ViewerReconnectPolicy
import blue.mariner.mariner.core.playback.events.ViewerStreamDecision
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.party.viewerFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerFrameDecoderTest {
    @Test
    fun `routes verified names and enrichment completion`() {
        assertEquals(
            setOf(ViewerInvalidationTarget.Downloads),
            route("download.updated", """{"event":"download.updated"}""").invalidations
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Parties),
            route("party.created", """{"event":"party.created"}""").invalidations
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Parties),
            route("party.ended", """{"event":"party.ended"}""").invalidations
        )
        assertTrue(
            route(
                "enrichment.progress",
                """{"event":"enrichment.progress","run_complete":true}"""
            ).invalidations.contains(ViewerInvalidationTarget.Home)
        )
        assertTrue(
            route(
                "enrichment.progress",
                """{"event":"enrichment.progress","run_complete":false}"""
            ).invalidations.isEmpty()
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Home, ViewerInvalidationTarget.Activity),
            route("scan.completed", """{"event":"scan.completed"}""").invalidations
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Activity, ViewerInvalidationTarget.Devices),
            route("session.revoked", """{"event":"session.revoked"}""").invalidations
        )
        assertTrue(
            ViewerEventPolicy.route("unknown.event").invalidations.isEmpty()
        )
    }

    @Test
    fun `error frame closes stream while malformed and mismatched frames are dropped`() {
        val error = ViewerFrameDecoder.routing(SseFrame(event = "error", data = "lagged"))
        assertTrue(error?.closesStream == true)
        val payloadError = ViewerFrameDecoder.routing(
            SseFrame(event = "error", data = """{"event":"error"}""")
        )
        assertTrue(payloadError?.closesStream == true)
        assertNull(
            ViewerFrameDecoder.routing(
                SseFrame(
                    event = "download.updated",
                    data = """{"event":"party.created","party_id":"p"}"""
                )
            )
        )
        assertNull(
            ViewerFrameDecoder.routing(SseFrame(event = "download.updated", data = "not json"))
        )
        assertNull(ViewerFrameDecoder.routing(SseFrame(event = null, data = """{"value":1}""")))
        val unknown = ViewerFrameDecoder.routing(
            SseFrame(event = "future.event", data = """{"event":"future.event"}""")
        )
        assertTrue(unknown?.knownName == null)
        assertTrue(unknown?.invalidations?.isEmpty() == true)
        assertTrue(ViewerEventName.entries.isNotEmpty())
    }

    private fun route(event: String, data: String) =
        ViewerFrameDecoder.routing(SseFrame(event = event, data = data))!!
}

class ViewerInvalidationBusTest {
    @Test
    fun `signals per target and coalesces bursts to one trailing refresh`() = runTest {
        val bus = ViewerInvalidationBus()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var calls = 0
        val job = bus.observe(ViewerInvalidationTarget.Parties, backgroundScope) {
            calls += 1
            if (calls == 1) {
                firstStarted.complete(Unit)
                releaseFirst.await()
            }
        }
        runCurrent()
        bus.signal(setOf(ViewerInvalidationTarget.Parties))
        runCurrent()
        firstStarted.await()
        bus.signal(setOf(ViewerInvalidationTarget.Parties))
        bus.signal(setOf(ViewerInvalidationTarget.Parties))
        bus.signal(setOf(ViewerInvalidationTarget.Parties))
        runCurrent()
        assertEquals(1, calls)
        releaseFirst.complete(Unit)
        runCurrent()
        assertEquals(2, calls)
        bus.signal(setOf(ViewerInvalidationTarget.Home))
        runCurrent()
        assertEquals(2, calls)
        assertTrue(bus.revision(ViewerInvalidationTarget.Home).value > 0L)
        job.cancel()
    }

    @Test
    fun `trailing refresh keeps at most one pending operation`() = runTest {
        val refresh = ViewerTrailingRefresh(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        val runs = mutableListOf<String>()
        refresh.request {
            runs += "first"
            gate.await()
        }
        runCurrent()
        refresh.request { runs += "second" }
        refresh.request { runs += "third" }
        assertEquals(listOf("first"), runs)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("first", "third"), runs)
    }
}

class ViewerEventCoordinatorResumeTest {
    @Test
    fun `viewer coordinator propagates frame ids on app reconnect`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            if (calls == 1) {
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    emit(
                        SseStreamEvent.Frame(
                            SseFrame(
                                data = """{"event":"download.updated"}""",
                                event = "download.updated",
                                id = "41"
                            )
                        )
                    )
                    throw MarinerError.Network(java.io.IOException("drop"))
                }
            } else {
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    awaitCancellation()
                }
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = ViewerReconnectPolicy(maxAttempts = 2).copy(),
            sleep = {},
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(2, calls)
        assertEquals(listOf(null, "41"), gateway.viewerEventLastIds)
        coordinator.onBackground()
    }

    @Test
    fun `production single-attempt gateway honors 503 retry after floor without early retry`() =
        kotlinx.coroutines.runBlocking {
            mockwebserver3.MockWebServer().use { server ->
                server.enqueue(
                    mockwebserver3.MockResponse.Builder()
                        .code(503)
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Retry-After", "5")
                        .body("""{"code":"service_unavailable","message":"busy"}""")
                        .build()
                )
                server.enqueue(
                    mockwebserver3.MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/event-stream")
                        .body("")
                        .build()
                )
                server.start()
                val base = server.url("/").toString().trimEnd('/')
                val session = FakeSessionGateway(testSession(serverUrl = base))
                session.client = blue.mariner.mariner.core.api.MarinerApiClient(
                    baseUrl = base,
                    credentials = blue.mariner.mariner.core.api.AuthCredentialsProvider {
                        blue.mariner.mariner.core.api.AuthCredentials(
                            "session-token",
                            "device-token"
                        )
                    }
                )
                val gateway = blue.mariner.mariner.party.SessionPartyGateway(
                    session,
                    blue.mariner.mariner.playback.FakePlaybackGateway()
                )
                val delays = java.util.concurrent.CopyOnWriteArrayList<Long>()
                val firstDelay = CompletableDeferred<Long>()
                val releaseDelay = CompletableDeferred<Unit>()
                val scope = kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.SupervisorJob() +
                        kotlinx.coroutines.Dispatchers.Default
                )
                val coordinator = ViewerEventCoordinator(
                    sessionGateway = session,
                    partyGateway = gateway,
                    invalidations = ViewerInvalidationBus(),
                    scope = scope,
                    policy = ViewerReconnectPolicy(
                        initialDelay = 1.0,
                        maxDelay = 30.0,
                        maxAttempts = 2,
                        maxJitter = 0.25
                    ),
                    sleep = { millis ->
                        delays += millis
                        if (delays.size == 1) {
                            firstDelay.complete(millis)
                            releaseDelay.await()
                        }
                    },
                    jitter = { 0.0 }
                )
                try {
                    coordinator.onSessionChanged(session.sessionState.value)
                    coordinator.onForeground()
                    val delayMillis = kotlinx.coroutines.withTimeout(5_000L) {
                        firstDelay.await()
                    }
                    assertEquals(5_000L, delayMillis)
                    kotlinx.coroutines.delay(150L)
                    assertEquals(1, server.requestCount)
                    releaseDelay.complete(Unit)
                    kotlinx.coroutines.withTimeout(5_000L) {
                        while (server.requestCount < 2) {
                            kotlinx.coroutines.delay(10L)
                        }
                    }
                } finally {
                    coordinator.onBackground()
                    scope.cancel()
                }
            }
        }
}

class ViewerEventCoordinatorTest {
    private val policy = ViewerReconnectPolicy(
        initialDelay = 1.0,
        maxDelay = 30.0,
        maxAttempts = 6,
        maxJitter = 0.25
    )

    @Test
    fun `does not start before foreground sign-in and stops on background and sign-out`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            val bus = ViewerInvalidationBus()
            var starts = 0
            gateway.viewerEventsHandler = {
                starts += 1
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    awaitCancellation()
                }
            }
            val coordinator = ViewerEventCoordinator(
                sessionGateway = session,
                partyGateway = gateway,
                invalidations = bus,
                scope = backgroundScope,
                policy = policy,
                sleep = {},
                jitter = { 0.0 }
            )
            coordinator.onSessionChanged(session.sessionState.value)
            runCurrent()
            assertEquals(0, starts)
            coordinator.onForeground()
            runCurrent()
            assertEquals(1, starts)
            coordinator.onBackground()
            runCurrent()
            assertEquals(1, starts)
            coordinator.onForeground()
            runCurrent()
            assertEquals(2, starts)
            session.sessionState.value = null
            coordinator.onSessionChanged(null)
            runCurrent()
            coordinator.onForeground()
            runCurrent()
            assertEquals(2, starts)
        }

    @Test
    fun `coalesces hints and refreshes all targets on reconnect`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        val delayGate = CompletableDeferred<Unit>()
        val delays = mutableListOf<Long>()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            if (calls == 1) {
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    emit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
                    emit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
                }
            } else {
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    awaitCancellation()
                }
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy,
            sleep = {
                delays += it
                if (delays.size == 1) delayGate.await()
            },
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(listOf(1000L), delays)
        assertTrue(bus.revision(ViewerInvalidationTarget.Downloads).value > 0L)
        assertEquals(0L, bus.revision(ViewerInvalidationTarget.Home).value)
        delayGate.complete(Unit)
        runCurrent()
        assertEquals(2, calls)
        assertTrue(bus.revision(ViewerInvalidationTarget.Home).value > 0L)
        assertTrue(bus.revision(ViewerInvalidationTarget.Parties).value > 0L)
        assertTrue(bus.revision(ViewerInvalidationTarget.Activity).value > 0L)
        assertTrue(bus.revision(ViewerInvalidationTarget.Devices).value > 0L)
        coordinator.onBackground()
    }

    @Test
    fun `honors connected reconnected flag for refreshes`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        gateway.viewerEventsHandler = {
            flow {
                emit(SseStreamEvent.Connected(reconnected = true))
                awaitCancellation()
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy,
            sleep = {},
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertTrue(bus.revision(ViewerInvalidationTarget.Home).value > 0L)
        coordinator.onBackground()
    }

    @Test
    fun `error frame closes the receiver and reconnects with bounded policy`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        val delayGate = CompletableDeferred<Unit>()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            if (calls == 1) {
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    emit(SseStreamEvent.Frame(SseFrame(event = "error", data = "lagged")))
                    awaitCancellation()
                }
            } else {
                flow {
                    emit(SseStreamEvent.Connected(reconnected = false))
                    awaitCancellation()
                }
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy,
            sleep = { delayGate.await() },
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(0L, bus.revision(ViewerInvalidationTarget.Downloads).value)
        delayGate.complete(Unit)
        runCurrent()
        assertEquals(2, calls)
        assertTrue(bus.revision(ViewerInvalidationTarget.Home).value > 0L)
        coordinator.onBackground()
    }

    @Test
    fun `repeated error frames stay bounded`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            flow {
                emit(SseStreamEvent.Connected(reconnected = false))
                emit(SseStreamEvent.Frame(SseFrame(event = "error", data = "lagged")))
                awaitCancellation()
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy.copy(maxAttempts = 2),
            sleep = {},
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(3, calls)
    }

    @Test
    fun `same account replacement rejects old stream expiry and opens a fresh stream`() = runTest {
        val sessions = DiscoveryBreadthSessionFixture()
        val gateway = FakePartyGateway()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls++
            flow {
                if (calls == 1) {
                    sessions.relogin()
                    throw MarinerError.Unauthorized()
                }
                awaitCancellation()
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessions,
            gateway,
            ViewerInvalidationBus(),
            backgroundScope
        )
        coordinator.onSessionChanged(sessions.session.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(0, sessions.unauthorizedCalls)
        coordinator.onSessionChanged(sessions.session.value)
        runCurrent()
        assertEquals(2, calls)
        coordinator.close()
    }

    @Test
    fun `401 is reported exactly once and stops retrying`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            flow {
                emit(SseStreamEvent.Connected(reconnected = false))
                throw MarinerError.Unauthorized()
            }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy,
            sleep = {},
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.sessionState.value)
    }

    @Test
    fun `exhausts bounded reconnect attempts then stops`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        val delays = mutableListOf<Long>()
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            flow { throw MarinerError.Network(java.io.IOException("drop")) }
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy.copy(maxAttempts = 2),
            sleep = { delays += it },
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(3, calls)
        assertEquals(listOf(1000L, 2000L), delays)
    }

    @Test
    fun `account switch cancels old stream and fences late frames`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        val first = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        val second = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            if (calls == 1) first else second
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy,
            sleep = {},
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        first.tryEmit(SseStreamEvent.Connected(reconnected = false))
        first.tryEmit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
        runCurrent()
        val revision = bus.revision(ViewerInvalidationTarget.Downloads).value
        assertTrue(revision > 0L)

        val nextSession = testSession(userId = "user-2", username = "other")
        session.sessionState.value = nextSession
        coordinator.onSessionChanged(nextSession)
        runCurrent()
        assertEquals(2, calls)
        first.tryEmit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
        runCurrent()
        assertEquals(revision, bus.revision(ViewerInvalidationTarget.Downloads).value)
        coordinator.onBackground()
    }

    @Test
    fun `background stops collection and foreground restarts it`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val bus = ViewerInvalidationBus()
        val first = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        val second = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        var calls = 0
        gateway.viewerEventsHandler = {
            calls += 1
            if (calls == 1) first else second
        }
        val coordinator = ViewerEventCoordinator(
            sessionGateway = session,
            partyGateway = gateway,
            invalidations = bus,
            scope = backgroundScope,
            policy = policy,
            sleep = {},
            jitter = { 0.0 }
        )
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
        runCurrent()
        first.tryEmit(SseStreamEvent.Connected(reconnected = false))
        first.tryEmit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
        runCurrent()
        val revision = bus.revision(ViewerInvalidationTarget.Downloads).value
        coordinator.onBackground()
        first.tryEmit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
        runCurrent()
        assertEquals(revision, bus.revision(ViewerInvalidationTarget.Downloads).value)
        coordinator.onForeground()
        runCurrent()
        assertEquals(2, calls)
        second.tryEmit(SseStreamEvent.Connected(reconnected = false))
        second.tryEmit(viewerFrame("download.updated", """{"event":"download.updated"}"""))
        runCurrent()
        assertTrue(bus.revision(ViewerInvalidationTarget.Downloads).value > revision)
        coordinator.onBackground()
    }
}

class UnusedSupervisorTest {
    @Test
    fun `supervisor resets attempts after open and bounds retries`() {
        val supervisor = ViewerEventStreamSupervisor(
            ViewerReconnectPolicy(initialDelay = 1.0, maxAttempts = 1, maxJitter = 0.0)
        )
        assertTrue(supervisor.start())
        assertFalse(supervisor.onOpened())
        val first = supervisor.onStreamEnded()
        assertTrue(first is ViewerStreamDecision.Retry)
        assertTrue(supervisor.onReconnectDelayElapsed())
        assertTrue(supervisor.onOpened())
        assertTrue(supervisor.onStreamEnded() is ViewerStreamDecision.Retry)
    }
}
