package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.ChatRequest
import blue.mariner.mariner.core.api.ControlAction
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PartyChatEvent
import blue.mariner.mariner.core.api.PartyChatMessageDto
import blue.mariner.mariner.core.api.PartyDetailResponse
import blue.mariner.mariner.core.api.PartyEndedEvent
import blue.mariner.mariner.core.api.PartyLiveEvent
import blue.mariner.mariner.core.api.PartyMemberDto
import blue.mariner.mariner.core.api.PartySeatDto
import blue.mariner.mariner.core.api.PartySessionDto
import blue.mariner.mariner.core.api.PartySummaryResponse
import blue.mariner.mariner.core.api.PartyTransportDto
import blue.mariner.mariner.core.api.PartyTransportEvent
import blue.mariner.mariner.core.api.PartyUpdatedEvent
import blue.mariner.mariner.core.api.SseFrame
import blue.mariner.mariner.core.api.SubtitleResponse
import blue.mariner.mariner.core.playback.PlaybackSubtitleKind
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomEvent
import blue.mariner.mariner.core.playback.party.PartyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyMappersTest {
    @Test
    fun `maps summary and drops blank ids and unknown states`() {
        val summary = PartyMappers.summary(
            PartySummaryResponse(
                id = "party-1",
                itemId = "item-1",
                itemTitle = "Arrival",
                posterUrl = "/poster",
                state = "live",
                seatCount = 3,
                createdByName = "Alex",
                createdByAvatarKey = "7"
            )
        )
        assertNotNull(summary)
        assertEquals("party-1", summary?.id)
        assertEquals(PartyState.Live, summary?.state)
        assertEquals(3, summary?.seatCount)
        assertTrue(summary?.isLive == true)

        assertNull(PartyMappers.summary(sampleSummaryResponse(id = " ")))
        assertNull(PartyMappers.summary(sampleSummaryResponse(state = "unknown")))
        assertEquals(
            listOf("party-1"),
            PartyMappers.summaries(
                listOf(
                    sampleSummaryResponse(id = "party-1"),
                    sampleSummaryResponse(id = "party-2", state = "pending")
                )
            ).map { it.id }
        )
    }

    @Test
    fun `maps full detail seats chat transport and session`() {
        val detail = PartyMappers.detail(
            sampleDetailResponse(
                recentChat = listOf(
                    sampleChatDto(id = 5, kind = "text", body = "Later"),
                    sampleChatDto(id = 2, kind = "text", body = "Earlier"),
                    sampleChatDto(id = 3, kind = "unknown", body = "Drop")
                )
            )
        )
        assertEquals("party-1", detail.id)
        assertEquals(PartyState.Live, detail.state)
        assertEquals("Alex", detail.createdBy.displayName)
        assertEquals("user-1", detail.seats.single().userId)
        assertEquals(listOf(2L, 5L), detail.recentChat.map { it.id })
        assertEquals(PartyChatKind.Text, detail.recentChat.first().kind)
        val transport = detail.transport
        assertNotNull(transport)
        assertTrue(transport?.playing == true)
        assertEquals(42.0, transport?.positionSeconds ?: 0.0, 0.0)
        assertEquals("Bob", transport?.pausedBy?.displayName)
        assertEquals("session-1", transport?.session?.sessionId)
        assertEquals(15.0, transport?.session?.sessionStartSeconds ?: 0.0, 0.0)
        assertEquals(listOf("720p", "1080p"), transport?.session?.tierNames)
        assertEquals("sub-1", transport?.session?.subtitleTrackId)
    }

    @Test
    fun `unknown detail state and malformed fields are typed decoding failures`() {
        val base = sampleDetailResponse()
        val malformed = listOf(
            base.copy(state = "weird"),
            base.copy(id = " "),
            base.copy(itemId = " "),
            base.copy(createdBy = PartyMemberDto(" ", "Ghost", null)),
            base.copy(durationSeconds = Double.NaN),
            base.copy(durationSeconds = -1.0),
            base.copy(
                transport = base.transport?.copy(positionSeconds = Double.NaN)
            ),
            base.copy(
                transport = base.transport?.copy(
                    session = base.transport?.session?.copy(sessionId = " ")
                )
            ),
            base.copy(
                transport = base.transport?.copy(
                    session = base.transport?.session?.copy(sessionStartSeconds = -2.0)
                )
            )
        )
        for (response in malformed) {
            val error = runCatching { PartyMappers.detail(response) }.exceptionOrNull()
            assertTrue(
                "expected typed decoding error for $response but was $error",
                error is MarinerError.Decoding
            )
        }
    }

    @Test
    fun `maps control actions and chat requests to server wire shapes`() {
        assertEquals(ControlAction.play(), PartyMappers.controlAction(PartyControlAction.Play))
        assertEquals(ControlAction.pause(), PartyMappers.controlAction(PartyControlAction.Pause))
        assertEquals(
            ControlAction.seek(12.5),
            PartyMappers.controlAction(PartyControlAction.Seek(12.5))
        )
        assertEquals(
            ControlAction.setSubtitle("sub-1"),
            PartyMappers.controlAction(PartyControlAction.SetSubtitle(" sub-1 "))
        )
        assertEquals(
            ControlAction.setSubtitle(null),
            PartyMappers.controlAction(PartyControlAction.SetSubtitle("  "))
        )
        assertEquals(
            ChatRequest(kind = "text", body = "Hello"),
            PartyMappers.chatRequest(PartyChatKind.Text, "Hello")
        )
        assertEquals(
            ChatRequest(kind = "reaction", body = "\uD83D\uDD25"),
            PartyMappers.chatRequest(PartyChatKind.Reaction, "\uD83D\uDD25")
        )
    }

    @Test
    fun `maps subtitle tracks and skips incomplete rows`() {
        val track = PartyMappers.subtitleTrack(
            SubtitleResponse(
                id = "sub-1",
                mediaItemId = "item-1",
                language = "en",
                title = "English",
                format = "hdmv_pgs_subtitle",
                source = "embedded",
                servable = false,
                burnable = true,
                forced = false,
                isDefault = false,
                hearingImpaired = false,
                trackIndex = 2,
                createdAt = 0,
                updatedAt = 0
            )
        )
        assertNotNull(track)
        assertEquals("sub-1", track?.id)
        assertEquals("item-1", track?.mediaItemId)
        assertEquals("hdmv_pgs_subtitle", track?.format)
        assertEquals(false, track?.servable)
        assertEquals(true, track?.burnable)
        assertEquals(PlaybackSubtitleKind.Image, track?.kind)
        assertNull(PartyMappers.subtitleTrack(sampleSubtitleResponse(id = " ")))
        assertNull(PartyMappers.subtitleTrack(sampleSubtitleResponse(format = " ")))
    }

    private fun sampleSummaryResponse(id: String = "party-1", state: String = "lobby") =
        PartySummaryResponse(
            id = id,
            itemId = "item-1",
            itemTitle = "Arrival",
            posterUrl = "/poster",
            state = state,
            seatCount = 1,
            createdByName = "Alex",
            createdByAvatarKey = null
        )

    private fun sampleChatDto(id: Long, kind: String, body: String) = PartyChatMessageDto(
        id = id,
        kind = kind,
        userId = "user-1",
        displayName = "Alex",
        body = body,
        avatarKey = "3"
    )

    private fun sampleDetailResponse(
        state: String = "live",
        recentChat: List<PartyChatMessageDto> = emptyList()
    ) = PartyDetailResponse(
        id = "party-1",
        itemId = "item-1",
        itemTitle = "Arrival",
        posterUrl = "/poster",
        state = state,
        createdBy = PartyMemberDto("user-1", "Alex", "1"),
        seats = listOf(PartySeatDto("user-1", "Alex", ready = true, connected = true, "1")),
        durationSeconds = 120.0,
        recentChat = recentChat,
        transport = PartyTransportDto(
            playing = true,
            positionSeconds = 42.0,
            pausedBy = PartyMemberDto("user-2", "Bob", null),
            session = PartySessionDto(
                sessionId = "session-1",
                sessionStartSeconds = 15.0,
                tierNames = listOf("720p", "1080p"),
                subtitleTrackId = "sub-1"
            )
        )
    )

    private fun sampleSubtitleResponse(id: String = "sub-1", format: String = "vtt") =
        SubtitleResponse(
            id = id,
            mediaItemId = "item-1",
            language = "en",
            title = "English",
            format = format,
            source = "embedded",
            servable = true,
            burnable = false,
            forced = false,
            isDefault = false,
            hearingImpaired = false,
            trackIndex = null,
            createdAt = 0,
            updatedAt = 0
        )
}

class PartyRoomEventDecoderTest {
    @Test
    fun `decodes updated transport live chat and ended frames`() {
        val updated = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.updated",
                data = """{"event":"party.updated","state":"lobby","seats":[
                    {"user_id":"user-1","display_name":"Alex","ready":true,"connected":true}
                ],"transport":null}"""
            )
        ) as PartyRoomEvent.Updated
        assertEquals(PartyState.Lobby, updated.state)
        assertEquals("user-1", updated.seats.single().userId)
        assertNull(updated.transport)

        val transport = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.transport",
                data = """{"event":"party.transport","transport":{
                    "playing":false,"position_seconds":12.0,
                    "session":{"session_id":"s1","session_start_seconds":0.0,"tier_names":[]}
                }}"""
            )
        ) as PartyRoomEvent.Transport
        assertEquals(12.0, transport.transport.positionSeconds, 0.0)
        assertEquals(false, transport.transport.playing)

        val live = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.live",
                data = """{"event":"party.live","transport":{
                    "playing":true,"position_seconds":5.0,
                    "session":{"session_id":"s1","session_start_seconds":0.0,"tier_names":[]}
                }}"""
            )
        )
        assertTrue(live is PartyRoomEvent.Live)

        val chat = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.chat",
                data = """{"event":"party.chat","message":{"id":9,"kind":"reaction",
                    "user_id":"user-2","display_name":"Bob","body":"fire"}}"""
            )
        ) as PartyRoomEvent.Chat
        assertEquals(9L, chat.message.id)
        assertEquals(PartyChatKind.Reaction, chat.message.kind)

        val ended = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.ended",
                data = """{"event":"party.ended","reason":"stream_failed"}"""
            )
        ) as PartyRoomEvent.Ended
        assertEquals(PartyEndReason.StreamFailed, ended.end.reason)
        val completed = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.ended",
                data = """{"event":"party.ended","reason":"item_completed"}"""
            )
        ) as PartyRoomEvent.Ended
        assertEquals(PartyEndReason.ItemCompleted, completed.end.reason)
        val unknownReason = PartyRoomEventDecoder.decode(
            SseFrame(
                event = "party.ended",
                data = """{"event":"party.ended","reason":"new_reason"}"""
            )
        ) as PartyRoomEvent.Ended
        assertNull(unknownReason.end.reason)
        assertEquals("new_reason", unknownReason.end.rawReason)
    }

    @Test
    fun `rejects mismatched event names malformed json and unknown events`() {
        assertNull(
            PartyRoomEventDecoder.decode(
                SseFrame(
                    event = "party.updated",
                    data = """{"event":"party.transport","transport":null}"""
                )
            )
        )
        assertNull(
            PartyRoomEventDecoder.decode(
                SseFrame(event = "party.chat", data = """{"event":"party.chat"""")
            )
        )
        assertNull(
            PartyRoomEventDecoder.decode(
                SseFrame(
                    event = "party.future",
                    data = """{"event":"party.future","value":1}"""
                )
            )
        )
        assertNull(
            PartyRoomEventDecoder.decode(
                SseFrame(
                    event = "party.updated",
                    data = """{"event":"party.updated","state":"unknown","seats":[]}"""
                )
            )
        )
        assertNull(
            PartyRoomEventDecoder.decode(
                SseFrame(
                    event = "party.chat",
                    data = """{"event":"party.chat","message":{"id":1,"kind":"other",
                        "user_id":"u","display_name":"N","body":"x"}}"""
                )
            )
        )
        assertNull(
            PartyRoomEventDecoder.decode(
                SseFrame(event = "party.transport", data = """{"event":"party.transport"}""")
            )
        )
    }

    @Test
    fun `server dto event names stay decodable`() {
        val event = PartyEndedEvent(event = "party.ended", reason = "stream_failed")
        assertEquals("party.ended", event.event)
        val updated =
            PartyUpdatedEvent(event = "party.updated", state = "lobby", seats = emptyList())
        assertEquals("lobby", updated.state)
        val transport = PartyTransportEvent(event = "party.transport", transport = null)
        assertNull(transport.transport)
        val live = PartyLiveEvent(event = "party.live", transport = null)
        assertNull(live.transport)
        val chat = PartyChatEvent(
            event = "party.chat",
            message = PartyChatMessageDto(1, "text", "u", "N", "hi")
        )
        assertEquals("hi", chat.message.body)
    }
}
