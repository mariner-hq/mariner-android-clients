package blue.mariner.mariner.core.playback.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartySessionRulesTest {
    private fun seat(
        userId: String,
        ready: Boolean = false,
        connected: Boolean = true,
        displayName: String = userId
    ) = PartySeat(
        userId = userId,
        displayName = displayName,
        ready = ready,
        connected = connected
    )

    private fun member(userId: String, displayName: String = userId) =
        PartyMember(userId = userId, displayName = displayName)

    private fun chat(id: Long, body: String = "m$id", kind: PartyChatKind = PartyChatKind.Text) =
        PartyChatMessage(
            id = id,
            kind = kind,
            userId = "host",
            displayName = "Host",
            body = body
        )

    private fun detail(
        state: PartyState = PartyState.Lobby,
        seats: List<PartySeat> = listOf(seat("host", ready = true)),
        transport: PartyTransport? = null,
        recentChat: List<PartyChatMessage> = emptyList()
    ) = PartyDetail(
        id = "p1",
        itemId = "i1",
        itemTitle = "Movie",
        posterUrl = "/poster",
        state = state,
        createdBy = member("host", "Host"),
        seats = seats,
        durationSeconds = 100.0,
        recentChat = recentChat,
        transport = transport
    )

    private fun session(id: String = "s1", start: Double = 20.0, subtitleTrackId: String? = null) =
        PartySessionInfo(
            sessionId = id,
            sessionStartSeconds = start,
            subtitleTrackId = subtitleTrackId
        )

    private fun transport(
        sessionId: String = "s1",
        position: Double = 30.0,
        playing: Boolean = true
    ) = PartyTransport(
        playing = playing,
        positionSeconds = position,
        session = session(sessionId)
    )

    @Test
    fun `roles distinguish seated host seated member and guest`() {
        val room = detail(seats = listOf(seat("host"), seat("alice")))
        assertEquals(PartyRole.Host, PartySessionRules.role(room, "host"))
        assertEquals(PartyRole.Member, PartySessionRules.role(room, "alice"))
        assertEquals(PartyRole.Guest, PartySessionRules.role(room, "bob"))
        assertEquals(PartyRole.Guest, PartySessionRules.role(room, " "))
        val hostLeft = detail(seats = listOf(seat("alice")))
        assertEquals(PartyRole.Guest, PartySessionRules.role(hostLeft, "host"))
    }

    @Test
    fun `presence counts own seat and connected seats in ready gate`() {
        val room = detail(
            seats = listOf(
                seat("host", ready = false, connected = true),
                seat("alice", ready = true, connected = true),
                seat("away-ready", ready = true, connected = false),
                seat("away-not-ready", ready = false, connected = false)
            )
        )
        val gate = PartyPresence.readyGate(room.seats, "host")
        assertEquals(2, gate.presentCount)
        assertEquals(1, gate.readyCount)
        assertFalse(gate.everyoneReady)

        val ownSeatPresent = PartyPresence.readyGate(
            listOf(seat("host", ready = true, connected = false)),
            "host"
        )
        assertEquals(1, ownSeatPresent.presentCount)
        assertEquals(1, ownSeatPresent.readyCount)
        assertFalse(ownSeatPresent.everyoneReady)

        val ready = PartyPresence.readyGate(
            listOf(
                seat("host", ready = true, connected = true),
                seat("alice", ready = true, connected = true),
                seat("away", ready = false, connected = false)
            ),
            "host"
        )
        assertEquals(2, ready.presentCount)
        assertEquals(2, ready.readyCount)
        assertTrue(ready.everyoneReady)
        assertEquals(2, PartyPresence.watchingCount(room.seats))
        assertTrue(PartyPresence.isPresent(seat("me", connected = false), "me"))
        assertFalse(PartyPresence.isPresent(seat("other", connected = false), "me"))
    }

    @Test
    fun `join eligibility covers lobby live full duplicate and missing viewer`() {
        val lobby = detail(seats = listOf(seat("host")))
        assertTrue(PartySessionRules.canJoin(lobby, "alice").allowed)
        assertFalse(PartySessionRules.joinRequiresLiveConfirmation(lobby))
        val live = lobby.copy(state = PartyState.Live)
        assertTrue(PartySessionRules.canJoin(live, "alice").allowed)
        assertTrue(PartySessionRules.joinRequiresLiveConfirmation(live))
        assertEquals(
            PartyActionBlockReason.AlreadyMember,
            PartySessionRules.canJoin(lobby, "host").reason
        )
        assertEquals(
            PartyActionBlockReason.MissingViewer,
            PartySessionRules.canJoin(lobby, " ").reason
        )

        val seven = detail(seats = (0 until 7).map { seat("u$it") })
        assertTrue(PartySessionRules.canJoin(seven, "new").allowed)
        val full = detail(seats = (0 until 8).map { seat("u$it") })
        assertEquals(
            PartyActionBlockReason.PartyFull,
            PartySessionRules.canJoin(full, "new").reason
        )
        assertEquals(8, PartySessionRules.MAX_PARTICIPANTS)
        assertEquals(
            PartyActionBlockReason.PartyFull,
            PartySessionRules.canJoin(seven, "new", maxParticipants = 7).reason
        )
    }

    @Test
    fun `ready eligibility allows members in either state but UI shows lobby controls only`() {
        val lobby = detail(seats = listOf(seat("host"), seat("alice")))
        assertTrue(PartySessionRules.canSetReady(lobby, "alice").allowed)
        assertTrue(PartySessionRules.shouldShowReadyControls(lobby, "alice"))
        assertEquals(
            PartyActionBlockReason.NotAMember,
            PartySessionRules.canSetReady(lobby, "bob").reason
        )
        assertEquals(
            PartyActionBlockReason.MissingViewer,
            PartySessionRules.canSetReady(lobby, "").reason
        )
        val live = lobby.copy(state = PartyState.Live)
        assertTrue(PartySessionRules.canSetReady(live, "alice").allowed)
        assertFalse(PartySessionRules.shouldShowReadyControls(live, "alice"))
    }

    @Test
    fun `start requires lobby membership and everyone present ready`() {
        val readyLobby = detail(
            state = PartyState.Lobby,
            seats = listOf(
                seat("host", ready = true, connected = false),
                seat("alice", ready = true, connected = true)
            )
        )
        assertTrue(PartySessionRules.canStart(readyLobby, "host").allowed)

        val alone = detail(seats = listOf(seat("host", ready = true, connected = true)))
        assertEquals(
            PartyActionBlockReason.ReadyGateNotMet,
            PartySessionRules.canStart(alone, "host").reason
        )

        val notReady = readyLobby.copy(
            seats = listOf(seat("host", ready = true), seat("alice", ready = false))
        )
        assertEquals(
            PartyActionBlockReason.ReadyGateNotMet,
            PartySessionRules.canStart(notReady, "host").reason
        )

        val awayIgnored = readyLobby.copy(
            seats = listOf(
                seat("host", ready = true),
                seat("alice", ready = true),
                seat("away", ready = false, connected = false)
            )
        )
        assertTrue(PartySessionRules.canStart(awayIgnored, "host").allowed)

        assertEquals(
            PartyActionBlockReason.NotAMember,
            PartySessionRules.canStart(readyLobby, "bob").reason
        )
        assertEquals(
            PartyActionBlockReason.MissingViewer,
            PartySessionRules.canStart(readyLobby, " ").reason
        )
        assertEquals(
            PartyActionBlockReason.AlreadyStarted,
            PartySessionRules.canStart(readyLobby.copy(state = PartyState.Live), "host").reason
        )
    }

    @Test
    fun `leave and controls require membership and controls are not host only`() {
        val live = detail(
            state = PartyState.Live,
            seats = listOf(seat("host"), seat("alice"))
        )
        assertTrue(PartySessionRules.canLeave(live, "alice").allowed)
        assertEquals(
            PartyActionBlockReason.NotAMember,
            PartySessionRules.canLeave(live, "bob").reason
        )
        for (action in listOf(
            PartyAction.ControlPlay,
            PartyAction.ControlPause,
            PartyAction.ControlSeek,
            PartyAction.ControlSetSubtitle,
            PartyAction.Chat
        )) {
            assertTrue("host $action", PartySessionRules.canControl(live, "host", action).allowed)
            assertTrue(
                "member $action",
                PartySessionRules.canControl(live, "alice", action).allowed
            )
            assertEquals(
                "guest $action",
                PartyActionBlockReason.NotAMember,
                PartySessionRules.canControl(live, "bob", action).reason
            )
        }
        assertTrue(PartySessionRules.canChat(live, "alice").allowed)
        val lobby = live.copy(state = PartyState.Lobby)
        assertEquals(
            PartyActionBlockReason.NotLive,
            PartySessionRules.canControl(lobby, "alice", PartyAction.ControlPlay).reason
        )
        assertEquals(
            PartyActionBlockReason.NotLive,
            PartySessionRules.canChat(lobby, "alice").reason
        )
        assertTrue(PartySessionRules.canControl(lobby, "alice", PartyAction.Leave).allowed)
        assertTrue(PartySessionRules.canControl(lobby, "alice", PartyAction.SetReady).allowed)
        assertEquals(
            PartyActionBlockReason.AlreadyMember,
            PartySessionRules.canControl(lobby, "host", PartyAction.Join).reason
        )
        assertEquals(
            PartyActionBlockReason.ReadyGateNotMet,
            PartySessionRules.canControl(lobby, "host", PartyAction.Start).reason
        )
    }

    @Test
    fun `room stream opens for seated watchers unless a live lobby hub is parked`() {
        val lobby = detail(seats = listOf(seat("host")))
        assertTrue(PartySessionRules.shouldOpenRoomStream(lobby, "host"))
        assertTrue(PartySessionRules.shouldOpenRoomStream(lobby, "host", watching = false))
        assertFalse(PartySessionRules.shouldOpenRoomStream(lobby, "bob"))
        val live = lobby.copy(state = PartyState.Live)
        assertTrue(PartySessionRules.shouldOpenRoomStream(live, "host", watching = true))
        assertFalse(PartySessionRules.shouldOpenRoomStream(live, "host", watching = false))
    }

    @Test
    fun `detail computed properties reflect live transport and seats`() {
        val live = detail(
            state = PartyState.Live,
            seats = listOf(seat("host"), seat("alice", connected = false)),
            transport = PartyTransport(
                playing = true,
                positionSeconds = 30.0,
                session = session(subtitleTrackId = "sub-1")
            )
        )
        assertTrue(live.isLive)
        assertEquals(1, live.watchingCount)
        assertEquals("host", live.connectedSeats.single().userId)
        assertEquals("sub-1", live.sharedSubtitleTrackId)
        assertTrue(live.isSynced)
        assertFalse(live.copy(transport = live.transport?.copy(playing = false)).isSynced)
        assertFalse(live.copy(state = PartyState.Lobby).isSynced)
        assertEquals("alice", live.seatFor("alice")?.userId)
        assertNull(live.seatFor("bob"))
        assertEquals(PartyState.Lobby, PartyState.fromWire(" lobby "))
        assertNull(PartyState.fromWire("ended"))
        assertEquals(PartyChatKind.Reaction, PartyChatKind.fromWire("reaction"))
        assertNull(PartyChatKind.fromWire("unknown"))
    }

    @Test
    fun `room state merges snapshots and treats updated transport null as clearing`() {
        val initial = detail(
            state = PartyState.Lobby,
            seats = listOf(seat("host"), seat("alice")),
            transport = transport()
        )
        val state = PartyRoomState(initial)
        val generation = state.beginStream()
        val updated = state.apply(
            PartyRoomEvent.Updated(
                state = PartyState.Live,
                seats = listOf(seat("host"), seat("alice", ready = true)),
                transport = null
            ),
            generation,
            viewerId = "host"
        ) as PartyRoomUpdate.Applied
        assertEquals(PartyState.Live, updated.detail.state)
        assertNull(updated.detail.transport)
        assertEquals(2, updated.detail.seats.size)

        val transported = state.apply(
            PartyRoomEvent.Transport(transport("s2")),
            generation,
            viewerId = "host"
        ) as PartyRoomUpdate.Applied
        assertEquals("s2", transported.detail.transport?.session?.sessionId)

        val liveEvent = state.apply(
            PartyRoomEvent.Live(transport("s3")),
            generation,
            viewerId = "host"
        ) as PartyRoomUpdate.Applied
        assertEquals(PartyState.Live, liveEvent.detail.state)
        assertEquals("s3", liveEvent.detail.transport?.session?.sessionId)
    }

    @Test
    fun `room state fences stale REST snapshots and rejects live to lobby regression`() {
        val lobby = detail(state = PartyState.Lobby, seats = listOf(seat("host"), seat("alice")))
        val state = PartyRoomState(lobby)
        val generation = state.beginStream()
        val baseline = state.revision
        val live = detail(
            state = PartyState.Live,
            seats = listOf(seat("host"), seat("alice")),
            transport = transport("live-session")
        )
        val applied = state.apply(PartyRoomEvent.Live(transport("live-session")), generation) as
            PartyRoomUpdate.Applied
        assertEquals(PartyState.Live, applied.detail.state)
        assertTrue(state.revision > baseline)

        assertEquals(
            PartyRoomUpdate.IgnoredStale,
            state.applyResync(
                fresh = lobby,
                generation = generation,
                viewerId = "host",
                expectedRevision = baseline
            )
        )
        assertEquals(
            PartyRoomUpdate.IgnoredStale,
            state.applyResync(
                fresh = lobby,
                generation = generation,
                viewerId = "host"
            )
        )
        assertEquals("live-session", state.detail?.transport?.session?.sessionId)

        val currentRevision = state.revision
        val fresh = live.copy(seats = listOf(seat("host", ready = true), seat("alice")))
        val accepted = state.applyResync(
            fresh = fresh,
            generation = generation,
            viewerId = "host",
            expectedRevision = currentRevision
        ) as PartyRoomUpdate.Applied
        assertTrue(accepted.detail.seats.first().ready)
        assertEquals(PartyState.Live, accepted.detail.state)

        val lobbyWithTransport = PartyRoomState(lobby)
        val transportGen = lobbyWithTransport.beginStream()
        val promoted = lobbyWithTransport.apply(
            PartyRoomEvent.Transport(transport("promoted-session")),
            transportGen
        ) as PartyRoomUpdate.Applied
        assertEquals(PartyState.Live, promoted.detail.state)
        assertEquals("promoted-session", promoted.detail.transport?.session?.sessionId)
    }

    @Test
    fun `room state dedupes bounds orders and backfills chat`() {
        val initial = detail(recentChat = listOf(chat(1, "one"), chat(3, "three")))
        val state = PartyRoomState(initial)
        val generation = state.beginStream()
        val first = state.apply(
            PartyRoomEvent.Chat(chat(2, "two")),
            generation
        ) as PartyRoomUpdate.Applied
        assertTrue(first.isNewChat)
        assertEquals(listOf(1L, 2L, 3L), first.detail.recentChat.map { it.id })

        val duplicate = state.apply(
            PartyRoomEvent.Chat(chat(2, "changed")),
            generation
        ) as PartyRoomUpdate.Applied
        assertFalse(duplicate.isNewChat)
        assertEquals("two", duplicate.detail.recentChat.first { it.id == 2L }.body)

        val late = state.apply(
            PartyRoomEvent.Chat(chat(0, "zero")),
            generation
        ) as PartyRoomUpdate.Applied
        assertTrue(late.isNewChat)
        assertEquals(listOf(0L, 1L, 2L, 3L), late.detail.recentChat.map { it.id })

        state.apply(PartyRoomEvent.Chat(chat(5, "five")), generation)
        val fresh = initial.copy(
            recentChat = listOf(chat(1, "fresh-one"), chat(2, "fresh-two"), chat(4, "fresh-four"))
        )
        val resync = state.applyResync(fresh, generation) as PartyRoomUpdate.Applied
        assertEquals(
            listOf(1L, 2L, 4L, 5L),
            resync.detail.recentChat.map { it.id }
        )
        assertEquals(
            "fresh-one",
            resync.detail.recentChat.first { it.id == 1L }.body
        )
        assertEquals("five", resync.detail.recentChat.first { it.id == 5L }.body)

        val emptyFresh = fresh.copy(recentChat = emptyList())
        val kept = state.applyResync(emptyFresh, generation) as PartyRoomUpdate.Applied
        assertEquals(listOf(1L, 2L, 4L, 5L), kept.detail.recentChat.map { it.id })

        val bounded = state.applyResync(
            fresh = initial,
            generation = generation,
            maxChatHistory = 2
        ) as PartyRoomUpdate.Applied
        assertEquals(listOf(4L, 5L), bounded.detail.recentChat.map { it.id })
    }

    @Test
    fun `room state fences stale generations ended rooms and access loss`() {
        val initial = detail(seats = listOf(seat("host"), seat("alice")))
        val state = PartyRoomState(initial)
        val staleGeneration = state.beginStream()
        val currentGeneration = state.beginStream()
        assertEquals(
            PartyRoomUpdate.IgnoredStale,
            state.apply(
                PartyRoomEvent.Updated(PartyState.Live, initial.seats, transport()),
                staleGeneration,
                viewerId = "host"
            )
        )
        assertEquals(
            PartyRoomUpdate.IgnoredStale,
            state.applyResync(initial, staleGeneration, viewerId = "host")
        )
        assertNull(state.ended)

        val ended = state.apply(
            PartyRoomEvent.Ended(PartyEndEvent.fromWire("stream_failed")),
            currentGeneration,
            viewerId = "host"
        ) as PartyRoomUpdate.Ended
        assertEquals(PartyEndReason.StreamFailed, ended.event.reason)
        assertEquals("stream_failed", ended.event.rawReason)
        assertEquals(
            PartyRoomUpdate.IgnoredEnded,
            state.apply(PartyRoomEvent.Transport(transport()), currentGeneration)
        )
        assertEquals(
            PartyRoomUpdate.IgnoredEnded,
            state.applyResync(initial, currentGeneration)
        )

        val noDetail = PartyRoomState()
        assertEquals(
            PartyRoomUpdate.IgnoredNoDetail,
            noDetail.apply(PartyRoomEvent.Updated(PartyState.Lobby, emptyList(), null))
        )
        assertTrue(
            noDetail.apply(
                PartyRoomEvent.Ended(PartyEndEvent.fromWire("stream_failed"))
            ) is PartyRoomUpdate.Ended
        )

        val accessState = PartyRoomState(initial)
        val gen = accessState.beginStream()
        val lost = accessState.apply(
            PartyRoomEvent.Updated(
                PartyState.Lobby,
                listOf(seat("host")),
                null
            ),
            gen,
            viewerId = "alice"
        )
        assertTrue(lost is PartyRoomUpdate.AccessLost)
        assertEquals(1, (lost as PartyRoomUpdate.AccessLost).detail.seats.size)
        val resyncLost = accessState.applyResync(
            initial.copy(seats = listOf(seat("host"))),
            gen,
            viewerId = "alice"
        )
        assertTrue(resyncLost is PartyRoomUpdate.AccessLost)
        assertNull(PartyEndReason.fromWire("other"))
        assertEquals("other", PartyEndEvent.fromWire("other").rawReason)
        assertNull(PartyEndEvent.fromWire("other").reason)
    }
}
