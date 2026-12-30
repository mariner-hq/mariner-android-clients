package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyRoomEvent
import blue.mariner.mariner.core.playback.party.PartyRoomReconnectPolicy
import blue.mariner.mariner.core.playback.party.PartyRoomState
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import blue.mariner.mariner.core.playback.party.PartyState
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyRoomStreamTest {
    @Test
    fun `open recovers a pause between snapshot and subscription without any frames`() = runTest {
        val gateway = FakePartyGateway()
        val room = PartyRoomState(gateway.party("party-1"))
        val paused = samplePartyDetail(
            state = PartyState.Live,
            transport = samplePartyTransport(playing = false)
        )
        gateway.partyEventsHandler = {
            flow {
                gateway.partyHandler = { paused }
                emit(SseStreamEvent.Connected(false))
                awaitCancellation()
            }
        }
        val stream = createStream(
            gateway = gateway,
            sleeps = mutableListOf(),
            beginGeneration = room::beginStream,
            onEvent = { _, _ -> },
            onResync = { fresh, generation -> room.applyResync(fresh, generation, "user-1") }
        )
        stream.start()
        testScheduler.runCurrent()
        stream.stop()
        assertEquals(paused, room.detail)
    }

    @Test
    fun `401 is terminal unauthorized without resync or backoff`() = runTest {
        val gateway = FakePartyGateway()
        val events = CopyOnWriteArrayList<String>()
        val sleeps = CopyOnWriteArrayList<Long>()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            flow { throw MarinerError.Unauthorized() }
        }
        var generation = 0L
        val stream = createStream(
            gateway = gateway,
            sleeps = sleeps,
            beginGeneration = { ++generation },
            onEvent = { _, _ -> events += "event" },
            onUnauthorized = { events += "unauthorized" }
        )
        stream.start()
        testScheduler.advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(listOf("unauthorized"), events)
        assertTrue(sleeps.isEmpty())
        assertTrue(gateway.partyRequests.isEmpty())
    }

    @Test
    fun `404 resyncs detail before backoff and stops on gone room`() = runTest {
        val gateway = FakePartyGateway()
        val events = CopyOnWriteArrayList<String>()
        val sleeps = CopyOnWriteArrayList<Long>()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            flow { throw MarinerError.Server(404, code = "not_found") }
        }
        gateway.partyHandler = {
            throw MarinerError.Server(404, code = "not_found")
        }
        var generation = 0L
        val stream = createStream(
            gateway = gateway,
            sleeps = sleeps,
            beginGeneration = { ++generation },
            onEvent = { _, _ -> events += "event" },
            onRoomRemoved = { events += "removed" }
        )
        stream.start()
        testScheduler.advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(listOf("party-1"), gateway.partyRequests)
        assertEquals(listOf("removed"), events)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun `404 resync without viewer seat reports access lost`() = runTest {
        val gateway = FakePartyGateway()
        val sleeps = CopyOnWriteArrayList<Long>()
        val lostDetails = CopyOnWriteArrayList<PartyDetail>()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            flow { throw MarinerError.Server(404) }
        }
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Lobby,
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            )
        }
        var generation = 0L
        val stream = createStream(
            gateway = gateway,
            sleeps = sleeps,
            beginGeneration = { ++generation },
            onEvent = { _, _ -> },
            onAccessLost = { lostDetails += it ?: samplePartyDetail() }
        )
        stream.start()
        testScheduler.advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals("user-2", lostDetails.single().seats.single().userId)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun `404 rejection resyncs before backoff then backs off after resync`() = runTest {
        val gateway = FakePartyGateway()
        val order = CopyOnWriteArrayList<String>()
        val sleeps = CopyOnWriteArrayList<Long>()
        val generations = CopyOnWriteArrayList<Long>()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            if (calls == 1) {
                flow { throw MarinerError.Server(404) }
            } else {
                flow {
                    emit(
                        roomFrame(
                            "party.ended",
                            """{"event":"party.ended","reason":"stream_failed"}"""
                        )
                    )
                    awaitCancellation()
                }
            }
        }
        gateway.partyHandler = {
            order += "resync"
            samplePartyDetail(state = PartyState.Lobby, seats = listOf(samplePartySeat()))
        }
        var generation = 0L
        val stream = PartyRoomStream(
            partyGateway = gateway,
            partyId = "party-1",
            viewerId = "user-1",
            scope = this,
            beginGeneration = { ++generation },
            roomRevision = { 0L },
            onRecoveryExhausted = { error("Unexpected recovery failure") },
            onEvent = { _, eventGeneration ->
                generations += eventGeneration
                order += "event"
            },
            onResync = { _, _ -> order += "resync-callback" },
            onUnauthorized = {},
            onAccessLost = {},
            onRoomRemoved = {},
            policy = PartyRoomReconnectPolicy(),
            sleeper = PartySleeper { millis ->
                sleeps += millis
                order += "sleep"
            }
        )
        stream.start()
        testScheduler.advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals(listOf(1000L), sleeps)
        assertEquals(listOf("resync", "resync-callback", "sleep", "event"), order)
        assertEquals(listOf(2L), generations)
    }

    @Test
    fun `normal drop backs off then resyncs and events reset backoff`() = runTest {
        val gateway = FakePartyGateway()
        val sleeps = CopyOnWriteArrayList<Long>()
        val order = CopyOnWriteArrayList<String>()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            when (calls) {
                1, 2 -> flow { throw MarinerError.Network(java.io.IOException("drop")) }
                3 -> flow {
                    emit(
                        roomFrame(
                            "party.updated",
                            """{"event":"party.updated","state":"lobby",
                               "seats":[{"user_id":"user-1","display_name":"Alex",
                               "ready":false,"connected":true}]}"""
                        )
                    )
                    throw MarinerError.Network(java.io.IOException("drop"))
                }
                else -> flow {
                    emit(
                        roomFrame(
                            "party.ended",
                            """{"event":"party.ended","reason":"stream_failed"}"""
                        )
                    )
                    awaitCancellation()
                }
            }
        }
        gateway.partyHandler = {
            order += "resync"
            samplePartyDetail(state = PartyState.Lobby, seats = listOf(samplePartySeat()))
        }
        var generation = 0L
        val stream = PartyRoomStream(
            partyGateway = gateway,
            partyId = "party-1",
            viewerId = "user-1",
            scope = this,
            beginGeneration = { ++generation },
            roomRevision = { 0L },
            onRecoveryExhausted = { error("Unexpected recovery failure") },
            onEvent = { _, _ -> },
            onResync = { _, _ -> },
            onUnauthorized = {},
            onAccessLost = {},
            onRoomRemoved = {},
            policy = PartyRoomReconnectPolicy(initialDelay = 1.0, maximumDelay = 10.0),
            sleeper = PartySleeper { millis ->
                sleeps += millis
                order += "sleep"
            }
        )
        stream.start()
        testScheduler.advanceUntilIdle()
        assertEquals(4, calls)
        assertEquals(listOf(1000L, 2000L, 1000L), sleeps)
        assertEquals(3, gateway.partyRequests.size)
        assertEquals(
            listOf("sleep", "resync", "sleep", "resync", "sleep", "resync"),
            order.take(6)
        )
    }

    @Test
    fun `party ended event stops the loop and generations fence stale events`() = runTest {
        val gateway = FakePartyGateway()
        val received = CopyOnWriteArrayList<PartyRoomEvent>()
        val generations = CopyOnWriteArrayList<Long>()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            flow {
                emit(
                    roomFrame("party.ended", """{"event":"party.ended","reason":"stream_failed"}""")
                )
                awaitCancellation()
            }
        }
        var generation = 0L
        val stream = PartyRoomStream(
            partyGateway = gateway,
            partyId = "party-1",
            viewerId = "user-1",
            scope = this,
            beginGeneration = { ++generation },
            roomRevision = { 0L },
            onRecoveryExhausted = { error("Unexpected recovery failure") },
            onEvent = { event, eventGeneration ->
                received += event
                generations += eventGeneration
            },
            onResync = { _, _ -> },
            onUnauthorized = {},
            onAccessLost = {},
            onRoomRemoved = {}
        )
        stream.start()
        testScheduler.advanceUntilIdle()
        assertEquals(1, calls)
        val ended = received.single() as PartyRoomEvent.Ended
        assertEquals(
            blue.mariner.mariner.core.playback.party.PartyEndReason.StreamFailed,
            ended.end.reason
        )
        assertEquals(listOf(1L), generations)

        val roomState = PartyRoomState(samplePartyDetail())
        val staleGeneration = roomState.beginStream()
        val currentGeneration = roomState.beginStream()
        val stale = roomState.apply(
            PartyRoomEvent.Updated(
                state = PartyState.Lobby,
                seats = listOf(samplePartySeat()),
                transport = null
            ),
            generation = staleGeneration,
            viewerId = "user-1"
        )
        assertEquals(PartyRoomUpdate.IgnoredStale, stale)
        assertTrue(
            roomState.apply(
                PartyRoomEvent.Chat(samplePartyChatMessage()),
                generation = currentGeneration,
                viewerId = "user-1"
            ) is PartyRoomUpdate.Applied
        )
    }

    @Test
    fun `room stream reconnect propagates the last event id header value`() = runTest {
        val gateway = FakePartyGateway()
        var calls = 0
        gateway.partyEventsHandler = {
            calls += 1
            if (calls == 1) {
                flow {
                    emit(
                        SseStreamEvent.Frame(
                            blue.mariner.mariner.core.api.SseFrame(
                                data = """{"event":"party.updated","state":"lobby",
                                    "seats":[{"user_id":"user-1","display_name":"Alex",
                                    "ready":false,"connected":true}]}""",
                                event = "party.updated",
                                id = "17"
                            )
                        )
                    )
                    throw MarinerError.Network(java.io.IOException("drop"))
                }
            } else {
                flow {
                    emit(
                        roomFrame(
                            "party.ended",
                            """{"event":"party.ended","reason":"stream_failed"}""",
                            id = "18"
                        )
                    )
                    awaitCancellation()
                }
            }
        }
        gateway.partyHandler = { samplePartyDetail(state = PartyState.Lobby) }
        var generation = 0L
        val stream = createStream(
            gateway = gateway,
            sleeps = mutableListOf(),
            beginGeneration = { ++generation },
            onEvent = { _, _ -> }
        )
        stream.start()
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(null, "17"), gateway.partyEventLastIds)
        assertEquals(2, calls)
    }

    private fun TestScope.createStream(
        gateway: FakePartyGateway,
        sleeps: MutableList<Long>,
        beginGeneration: () -> Long,
        onEvent: (PartyRoomEvent, Long) -> Unit,
        onUnauthorized: () -> Unit = {},
        onAccessLost: (PartyDetail?) -> Unit = {},
        onRoomRemoved: () -> Unit = {},
        onResync: (PartyDetail, Long) -> Unit = { _, _ -> }
    ): PartyRoomStream = PartyRoomStream(
        partyGateway = gateway,
        partyId = "party-1",
        viewerId = "user-1",
        scope = this,
        beginGeneration = beginGeneration,
        roomRevision = { 0L },
        onRecoveryExhausted = { error("Unexpected recovery failure") },
        onEvent = onEvent,
        onResync = onResync,
        onUnauthorized = onUnauthorized,
        onAccessLost = onAccessLost,
        onRoomRemoved = onRoomRemoved,
        sleeper = PartySleeper { millis ->
            sleeps += millis
        }
    )
}
