package blue.mariner.mariner.core.playback.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyLiveSyncTest {
    private fun session(id: String = "s1", start: Double = 100.0) =
        PartySessionInfo(sessionId = id, sessionStartSeconds = start)

    private fun transport(
        session: PartySessionInfo? = session(),
        position: Double = 150.0,
        playing: Boolean = true
    ) = PartyTransport(playing = playing, positionSeconds = position, session = session)

    @Test
    fun `timebase maps player and content time with clamps and guards`() {
        val timebase = PartyTimebase(windowStart = 100.0, contentDuration = 300.0)
        assertEquals(100.0, timebase.contentTime(0.0), 0.0)
        assertEquals(150.0, timebase.contentTime(50.0), 0.0)
        assertEquals(300.0, timebase.contentTime(500.0), 0.0)
        assertEquals(0.0, timebase.contentTime(-200.0), 0.0)
        assertEquals(50.0, timebase.playerTime(150.0), 0.0)
        assertEquals(0.0, timebase.playerTime(50.0), 0.0)
        assertEquals(0.0, timebase.playerTime(Double.NaN), 0.0)
        assertEquals(0.0, timebase.contentTime(Double.NaN), 0.0)

        val unknown = PartyTimebase(windowStart = 50.0)
        assertEquals(100.0, unknown.contentTime(50.0), 0.0)
        assertEquals(0.0, unknown.contentTime(-200.0), 0.0)
        assertFalse(timebase.needsResync(50.0, 150.0))
        assertFalse(timebase.needsResync(50.0, 152.5))
        assertTrue(timebase.needsResync(50.0, 152.6))
        assertTrue(timebase.needsResync(52.6, 150.0))
        assertFalse(timebase.needsResync(50.0, 150.0, tolerance = 2.5))
        assertFalse(timebase.needsResync(Double.NaN, 150.0))
        assertFalse(timebase.needsResync(-1.0, 150.0))
        assertFalse(timebase.needsResync(50.0, 150.0, tolerance = -1.0))
        assertFalse(timebase.needsResync(50.0, 150.0, tolerance = Double.NaN))
    }

    @Test
    fun `sync rules compute drift guard rate and project position`() {
        assertEquals(2.0, PartyPlaybackSyncRules.driftSeconds(150.0, 148.0) ?: 0.0, 0.0)
        assertNull(PartyPlaybackSyncRules.driftSeconds(Double.NaN, 148.0))
        assertNull(PartyPlaybackSyncRules.driftSeconds(150.0, Double.POSITIVE_INFINITY))

        assertFalse(PartyPlaybackSyncRules.exceedsTolerance(2.5))
        assertFalse(PartyPlaybackSyncRules.exceedsTolerance(-2.5))
        assertTrue(PartyPlaybackSyncRules.exceedsTolerance(2.5001))
        assertTrue(PartyPlaybackSyncRules.exceedsTolerance(-2.5001))
        assertFalse(PartyPlaybackSyncRules.exceedsTolerance(null))
        assertFalse(PartyPlaybackSyncRules.exceedsTolerance(5.0, toleranceSeconds = -1.0))
        assertFalse(PartyPlaybackSyncRules.exceedsTolerance(Double.NaN))

        assertTrue(PartyPlaybackSyncRules.isAcceptablePlaybackRate(1.0))
        assertTrue(PartyPlaybackSyncRules.isAcceptablePlaybackRate(1.0 + 1e-10))
        assertFalse(PartyPlaybackSyncRules.isAcceptablePlaybackRate(1.001))
        assertFalse(PartyPlaybackSyncRules.isAcceptablePlaybackRate(0.5))
        assertFalse(PartyPlaybackSyncRules.isAcceptablePlaybackRate(2.0))
        assertFalse(PartyPlaybackSyncRules.isAcceptablePlaybackRate(0.0))
        assertFalse(PartyPlaybackSyncRules.isAcceptablePlaybackRate(Double.NaN))
        assertFalse(PartyPlaybackSyncRules.isAcceptablePlaybackRate(Double.POSITIVE_INFINITY))
        assertEquals(1.0, PartyPlaybackSyncRules.enforcedPlaybackRate(2.0), 0.0)
        assertEquals(1.0, PartyPlaybackSyncRules.PARTY_PLAYBACK_RATE, 0.0)

        assertEquals(12.0, PartyPlaybackSyncRules.projectedPosition(10.0, true, 2.0), 0.0)
        assertEquals(10.0, PartyPlaybackSyncRules.projectedPosition(10.0, false, 2.0), 0.0)
        assertEquals(10.0, PartyPlaybackSyncRules.projectedPosition(10.0, true, -2.0), 0.0)
        assertEquals(10.0, PartyPlaybackSyncRules.projectedPosition(10.0, true, Double.NaN), 0.0)
        assertEquals(100.0, PartyPlaybackSyncRules.projectedPosition(99.0, true, 5.0, 100.0), 0.0)
        assertEquals(0.0, PartyPlaybackSyncRules.projectedPosition(-5.0, true, 1.0), 0.0)
        assertEquals(0.0, PartyPlaybackSyncRules.projectedPosition(Double.NaN, true, 1.0), 0.0)
        assertEquals(
            0.0,
            PartyPlaybackSyncRules.projectedPosition(Double.POSITIVE_INFINITY, true, 1.0),
            0.0
        )
        assertEquals(
            Double.MAX_VALUE,
            PartyPlaybackSyncRules.projectedPosition(
                Double.MAX_VALUE,
                true,
                Double.MAX_VALUE
            ),
            0.0
        )
    }

    private fun directive(
        transport: PartyTransport,
        attachedSessionId: String? = "s1",
        playerSeconds: Double? = 0.0,
        isReady: Boolean = true,
        isPlaying: Boolean = true
    ) = PartyTransportSyncPlanner.directive(
        transport = transport,
        attachedSessionId = attachedSessionId,
        timebase = PartyTimebase(100.0, 300.0),
        playerSeconds = playerSeconds,
        isReady = isReady,
        hasItem = true,
        isPlaying = isPlaying
    )

    @Test
    fun `transport sync planner ignores malformed snapshots and attaches changed sessions`() {
        val base = transport()
        assertEquals(
            PartyTransportDirective.Ignore,
            directive(base.copy(session = null), attachedSessionId = null)
        )
        assertEquals(
            PartyTransportDirective.Ignore,
            directive(base.copy(session = session(id = " ")), attachedSessionId = null)
        )
        assertEquals(
            PartyTransportDirective.Ignore,
            directive(base.copy(positionSeconds = Double.NaN))
        )
        assertEquals(
            PartyTransportDirective.Ignore,
            directive(base.copy(positionSeconds = -1.0))
        )
        assertEquals(
            PartyTransportDirective.Ignore,
            directive(base.copy(session = session(start = Double.NaN)))
        )
        val attach = directive(base, attachedSessionId = null) as PartyTransportDirective.Attach
        assertEquals("s1", attach.session.sessionId)
        assertEquals(base, attach.transport)
        assertTrue(
            directive(base, attachedSessionId = "old") is PartyTransportDirective.Attach
        )
    }

    @Test
    fun `transport sync planner updates authoritative state and compensates drift with seek`() {
        val base = transport(position = 150.0, playing = true)

        val notReady = directive(
            base,
            playerSeconds = 10.0,
            isReady = false,
            isPlaying = false
        ) as PartyTransportDirective.Update
        assertEquals(150.0, notReady.update.positionSeconds, 0.0)
        assertTrue(notReady.update.playing)
        assertNull(notReady.update.seekPlayerSeconds)
        assertNull(notReady.update.localPlaybackChange)

        val inBand = directive(base, playerSeconds = 52.5) as PartyTransportDirective.Update
        assertNull(inBand.update.seekPlayerSeconds)
        assertNull(inBand.update.localPlaybackChange)

        val drifted = directive(base, playerSeconds = 60.0) as PartyTransportDirective.Update
        assertEquals(50.0, drifted.update.seekPlayerSeconds ?: -1.0, 0.0)

        val behind = directive(base, playerSeconds = 40.0) as PartyTransportDirective.Update
        assertEquals(50.0, behind.update.seekPlayerSeconds ?: -1.0, 0.0)

        val nullPlayer = directive(base, playerSeconds = null) as PartyTransportDirective.Update
        assertNull(nullPlayer.update.seekPlayerSeconds)

        val nanPlayer = directive(
            base,
            playerSeconds = Double.NaN
        ) as PartyTransportDirective.Update
        assertNull(nanPlayer.update.seekPlayerSeconds)
        val negativePlayer = directive(
            base,
            playerSeconds = -10.0
        ) as PartyTransportDirective.Update
        assertNull(negativePlayer.update.seekPlayerSeconds)

        val pausedTransport = base.copy(playing = false)
        val pauseChange = directive(
            pausedTransport,
            playerSeconds = 50.0
        ) as PartyTransportDirective.Update
        assertEquals(false, pauseChange.update.localPlaybackChange)
        val playChange = directive(
            base,
            playerSeconds = 50.0,
            isPlaying = false
        ) as PartyTransportDirective.Update
        assertEquals(true, playChange.update.localPlaybackChange)

        fun withTolerance(tolerance: Double) = PartyTransportSyncPlanner.directive(
            transport = base,
            attachedSessionId = "s1",
            timebase = PartyTimebase(100.0, 300.0),
            playerSeconds = 55.0,
            isReady = true,
            hasItem = true,
            isPlaying = true,
            tolerance = tolerance
        ) as PartyTransportDirective.Update
        assertNull(withTolerance(10.0).update.seekPlayerSeconds)
        assertNull(withTolerance(Double.NaN).update.seekPlayerSeconds)
    }

    @Test
    fun `seek hold clamps targets expires lands and pins display position`() {
        assertEquals(99.0, PartySeekHold.clampedTarget(150.0, 100.0), 0.0)
        assertEquals(99.0, PartySeekHold.clampedTarget(99.5, 100.0), 0.0)
        assertEquals(0.0, PartySeekHold.clampedTarget(-5.0, 100.0), 0.0)
        assertEquals(0.0, PartySeekHold.clampedTarget(Double.NaN, 100.0), 0.0)
        assertEquals(150.0, PartySeekHold.clampedTarget(150.0, 0.0), 0.0)
        assertEquals(150.0, PartySeekHold.clampedTarget(150.0, Double.NaN), 0.0)
        assertEquals(0.0, PartySeekHold.clampedTarget(150.0, 0.5), 0.0)

        val hold = PartySeekHold.started(targetSeconds = 50.0, nowSeconds = 1_000.0)
        assertEquals(50.0, hold.targetSeconds, 0.0)
        assertEquals(1_010.0, hold.deadline, 0.0)
        assertFalse(hold.isExpired(1_009.999))
        assertTrue(hold.isExpired(1_010.0))
        assertTrue(hold.isExpired(Double.NaN))

        assertTrue(hold.hasLanded(50.0))
        assertTrue(hold.hasLanded(51.0))
        assertTrue(hold.hasLanded(49.0))
        assertFalse(hold.hasLanded(51.001))
        assertFalse(hold.hasLanded(Double.NaN))
        assertFalse(hold.hasLanded(50.0, band = -1.0))

        assertEquals(50.0, hold.displayPosition(40.0, 1_005.0) ?: -1.0, 0.0)
        assertNull(hold.displayPosition(50.5, 1_005.0))
        assertEquals(50.0, hold.displayPosition(Double.NaN, 1_005.0) ?: -1.0, 0.0)
        assertNull(hold.displayPosition(40.0, 1_010.0))
        assertEquals(50.0, hold.displayPosition(50.6, 1_005.0, band = 0.5) ?: -1.0, 0.0)

        val sanitized = PartySeekHold.started(Double.NaN, Double.NaN, Double.NaN)
        assertEquals(0.0, sanitized.targetSeconds, 0.0)
        assertEquals(10.0, sanitized.deadline, 0.0)
        val zeroHold = PartySeekHold.started(10.0, 5.0, holdSeconds = 0.0)
        assertEquals(5.0, zeroHold.deadline, 0.0)
        assertTrue(zeroHold.isExpired(5.0))
    }

    @Test
    fun `room reconnect policy and failure classifications follow server semantics`() {
        val policy = PartyRoomReconnectPolicy()
        assertEquals(2.0, policy.nextDelay(1.0), 0.0)
        assertEquals(4.0, policy.nextDelay(2.0), 0.0)
        assertEquals(8.0, policy.nextDelay(4.0), 0.0)
        assertEquals(10.0, policy.nextDelay(8.0), 0.0)
        assertEquals(10.0, policy.nextDelay(10.0), 0.0)
        assertEquals(1.0, policy.nextDelay(0.0), 0.0)
        assertEquals(1.0, policy.nextDelay(-2.0), 0.0)
        assertEquals(1.0, policy.nextDelay(Double.NaN), 0.0)
        val zeroCap = PartyRoomReconnectPolicy(initialDelay = 1.0, maximumDelay = 0.0)
        assertEquals(0.0, zeroCap.nextDelay(1.0), 0.0)

        assertEquals(
            PartyStreamFailureClass.Cancelled,
            PartyRoomStreamPolicy.classifyStreamFailure(
                unauthorized = true,
                notFound = true,
                cancelled = true
            )
        )
        assertEquals(
            PartyStreamFailureClass.Unauthorized,
            PartyRoomStreamPolicy.classifyStreamFailure(
                unauthorized = true,
                notFound = true,
                cancelled = false
            )
        )
        assertTrue(
            PartyRoomStreamPolicy.classifyStreamFailure(
                unauthorized = false,
                notFound = true,
                cancelled = false
            ) is PartyStreamFailureClass.RejectedNotFound
        )
        val transient = PartyRoomStreamPolicy.classifyStreamFailure(
            unauthorized = false,
            notFound = false,
            cancelled = false
        )
        assertEquals(PartyStreamFailureClass.Transient, transient)
        assertFalse(
            PartyRoomStreamPolicy.pausesBeforeFirstResync(
                PartyStreamFailureClass.RejectedNotFound()
            )
        )
        assertTrue(PartyRoomStreamPolicy.pausesBeforeFirstResync(transient))
        assertTrue(
            PartyRoomStreamPolicy.pausesAfterRejectedResync(
                PartyStreamFailureClass.RejectedNotFound()
            )
        )
        assertFalse(PartyRoomStreamPolicy.pausesAfterRejectedResync(transient))

        assertEquals(
            PartyResyncOutcome.Cancelled,
            PartyRoomStreamPolicy.classifyResyncFailure(true, true, true)
        )
        assertEquals(
            PartyResyncOutcome.Unauthorized,
            PartyRoomStreamPolicy.classifyResyncFailure(true, true, false)
        )
        assertEquals(
            PartyResyncOutcome.Gone,
            PartyRoomStreamPolicy.classifyResyncFailure(false, true, false)
        )
        assertEquals(
            PartyResyncOutcome.Transient,
            PartyRoomStreamPolicy.classifyResyncFailure(false, false, false)
        )
    }

    @Test
    fun `reconnection resync ignores stale events and attaches or seeks fresh session`() {
        val initial = partyDetail(
            state = PartyState.Live,
            seats = listOf(seat("host", displayName = "Host", ready = true)),
            durationSeconds = 300.0,
            transport = transport(session("s1", 100.0), 150.0)
        )
        val room = PartyRoomState(initial)
        val oldGeneration = room.beginStream()
        val reconnectGeneration = room.beginStream()

        assertEquals(
            PartyRoomUpdate.IgnoredStale,
            room.apply(
                PartyRoomEvent.Transport(transport(session("s1", 100.0), 400.0)),
                oldGeneration,
                viewerId = "host"
            )
        )

        val freshSameSession = initial.copy(
            transport = transport(session("s1", 100.0), 200.0)
        )
        val resync = room.applyResync(freshSameSession, reconnectGeneration, viewerId = "host")
        assertTrue(resync is PartyRoomUpdate.Applied)
        val directive = PartyTransportSyncPlanner.directive(
            transport = (resync as PartyRoomUpdate.Applied).detail.transport
                ?: error("transport expected"),
            attachedSessionId = "s1",
            timebase = PartyTimebase(100.0, 300.0),
            playerSeconds = 10.0,
            isReady = true,
            hasItem = true,
            isPlaying = true
        ) as PartyTransportDirective.Update
        assertEquals(100.0, directive.update.seekPlayerSeconds ?: -1.0, 0.0)

        val freshNewSession = freshSameSession.copy(
            transport = transport(session("s2", 100.0), 200.0)
        )
        val changed = room.applyResync(freshNewSession, reconnectGeneration, viewerId = "host")
        val attached = PartyTransportSyncPlanner.directive(
            transport = (changed as PartyRoomUpdate.Applied).detail.transport
                ?: error("transport expected"),
            attachedSessionId = "s1",
            timebase = PartyTimebase(100.0, 300.0),
            playerSeconds = 10.0,
            isReady = true,
            hasItem = true,
            isPlaying = true
        )
        assertTrue(attached is PartyTransportDirective.Attach)
        assertEquals("s2", (attached as PartyTransportDirective.Attach).session.sessionId)
    }
}
