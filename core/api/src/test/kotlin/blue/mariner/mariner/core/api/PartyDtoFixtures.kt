package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal val partyDtoFixtures = listOf(
    DtoFixture("ChatRequest", ChatRequest.serializer()) { decoded ->
        assertEquals("text", decoded.kind)
        assertEquals("Hello there", decoded.body)
    },
    DtoFixture("ControlAction", ControlAction.serializer()) { decoded ->
        assertEquals("seek", decoded.action)
        assertEquals(42.5, decoded.position ?: 0.0, 0.0)
        assertNull(decoded.trackId)
    },
    DtoFixture("CreatePartyRequest", CreatePartyRequest.serializer()) { decoded ->
        assertEquals("item-1", decoded.itemId)
    },
    DtoFixture("PartyChatEvent", PartyChatEvent.serializer()) { decoded ->
        assertEquals("party.chat", decoded.event)
        assertEquals(7L, decoded.message.id)
        assertEquals("text", decoded.message.kind)
        assertEquals("Hello there", decoded.message.body)
    },
    DtoFixture("PartyChatMessageDto", PartyChatMessageDto.serializer()) { decoded ->
        assertEquals(7L, decoded.id)
        assertEquals("text", decoded.kind)
        assertEquals("user-1", decoded.userId)
        assertEquals("Alex", decoded.displayName)
        assertEquals("1", decoded.avatarKey)
        assertEquals("Hello there", decoded.body)
    },
    DtoFixture("PartyDetailResponse", PartyDetailResponse.serializer()) { decoded ->
        assertEquals("party-1", decoded.id)
        assertEquals("item-1", decoded.itemId)
        assertEquals("Sample Movie", decoded.itemTitle)
        assertEquals("/api/v1/items/item-1/images/poster", decoded.posterUrl)
        assertEquals("live", decoded.state)
        assertEquals("user-1", decoded.createdBy.userId)
        assertEquals(1, decoded.seats.size)
        assertEquals("user-1", decoded.seats.single().userId)
        assertTrue(decoded.seats.single().ready)
        assertTrue(decoded.seats.single().connected)
        assertEquals(7200.0, decoded.durationSeconds, 0.0)
        assertEquals(1, decoded.recentChat.size)
        assertEquals(7L, decoded.recentChat.single().id)
        val transport = decoded.transport
        assertNotNull(transport)
        assertTrue(transport?.playing == true)
        assertEquals(120.5, transport?.positionSeconds ?: 0.0, 0.0)
        assertEquals("user-2", transport?.pausedBy?.userId)
        assertEquals("party-session-1", transport?.session?.sessionId)
    },
    DtoFixture("PartyEndedEvent", PartyEndedEvent.serializer()) { decoded ->
        assertEquals("party.ended", decoded.event)
        assertEquals("stream_failed", decoded.reason)
    },
    DtoFixture("PartyLiveEvent", PartyLiveEvent.serializer()) { decoded ->
        assertEquals("party.live", decoded.event)
        assertTrue(decoded.transport?.playing == true)
    },
    DtoFixture("PartyMemberDto", PartyMemberDto.serializer()) { decoded ->
        assertEquals("user-1", decoded.userId)
        assertEquals("Alex", decoded.displayName)
        assertEquals("1", decoded.avatarKey)
    },
    DtoFixture("PartyPresenceEvent", PartyPresenceEvent.serializer()) { decoded ->
        assertEquals("party.created", decoded.event)
        assertEquals("party-1", decoded.partyId)
        assertEquals("lobby", decoded.state)
    },
    DtoFixture("PartySeatDto", PartySeatDto.serializer()) { decoded ->
        assertEquals("user-1", decoded.userId)
        assertEquals("Alex", decoded.displayName)
        assertEquals("1", decoded.avatarKey)
        assertTrue(decoded.ready)
        assertTrue(decoded.connected)
    },
    DtoFixture("PartySessionDto", PartySessionDto.serializer()) { decoded ->
        assertEquals("party-session-1", decoded.sessionId)
        assertEquals(12.5, decoded.sessionStartSeconds, 0.0)
        assertEquals(listOf("720p", "1080p"), decoded.tierNames)
        assertEquals("subtitle-1", decoded.subtitleTrackId)
    },
    DtoFixture("PartySummaryResponse", PartySummaryResponse.serializer()) { decoded ->
        assertEquals("party-1", decoded.id)
        assertEquals("item-1", decoded.itemId)
        assertEquals("Sample Movie", decoded.itemTitle)
        assertEquals("/api/v1/items/item-1/images/poster", decoded.posterUrl)
        assertEquals("lobby", decoded.state)
        assertEquals(2, decoded.seatCount)
        assertEquals("Alex", decoded.createdByName)
        assertEquals("1", decoded.createdByAvatarKey)
    },
    DtoFixture("PartyTransportDto", PartyTransportDto.serializer()) { decoded ->
        assertTrue(decoded.playing)
        assertEquals(120.5, decoded.positionSeconds, 0.0)
        assertEquals("user-2", decoded.pausedBy?.userId)
        assertEquals("Sam", decoded.pausedBy?.displayName)
        assertNull(decoded.pausedBy?.avatarKey)
        assertEquals("party-session-1", decoded.session?.sessionId)
        assertEquals("subtitle-1", decoded.session?.subtitleTrackId)
    },
    DtoFixture("PartyTransportEvent", PartyTransportEvent.serializer()) { decoded ->
        assertEquals("party.transport", decoded.event)
        assertTrue(decoded.transport?.playing == true)
    },
    DtoFixture("PartyUpdatedEvent", PartyUpdatedEvent.serializer()) { decoded ->
        assertEquals("party.updated", decoded.event)
        assertEquals("live", decoded.state)
        assertEquals(1, decoded.seats.size)
        assertEquals("user-1", decoded.seats.single().userId)
        assertTrue(decoded.transport?.playing == true)
    },
    DtoFixture("ReadyRequest", ReadyRequest.serializer()) { decoded ->
        assertTrue(decoded.ready)
    }
)
