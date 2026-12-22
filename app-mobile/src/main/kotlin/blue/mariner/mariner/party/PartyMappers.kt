package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.ChatRequest
import blue.mariner.mariner.core.api.ControlAction
import blue.mariner.mariner.core.api.PartyChatMessageDto
import blue.mariner.mariner.core.api.PartyDetailResponse
import blue.mariner.mariner.core.api.PartyMemberDto
import blue.mariner.mariner.core.api.PartySeatDto
import blue.mariner.mariner.core.api.PartySessionDto
import blue.mariner.mariner.core.api.PartySummaryResponse
import blue.mariner.mariner.core.api.PartyTransportDto
import blue.mariner.mariner.core.api.SubtitleResponse
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyChatMessage
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartySeat
import blue.mariner.mariner.core.playback.party.PartySessionInfo
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.core.playback.party.PartyTransport
import kotlinx.serialization.SerializationException

/** Maps the server party DTOs into the pure core playback party models. */
object PartyMappers {
    fun summary(response: PartySummaryResponse): PartySummary? {
        if (response.id.isBlank()) return null
        val state = PartyState.fromWire(response.state) ?: return null
        return PartySummary(
            id = response.id,
            itemId = response.itemId,
            itemTitle = response.itemTitle,
            posterUrl = response.posterUrl,
            state = state,
            seatCount = response.seatCount.coerceAtLeast(0),
            createdByName = response.createdByName,
            createdByAvatarKey = response.createdByAvatarKey
        )
    }

    fun summaries(responses: List<PartySummaryResponse>): List<PartySummary> =
        responses.mapNotNull(::summary)

    fun detail(response: PartyDetailResponse): PartyDetail {
        val state = PartyState.fromWire(response.state)
            ?: throw SerializationException("Unknown party state")
        if (response.id.isBlank()) throw SerializationException("Party id is blank")
        return PartyDetail(
            id = response.id,
            itemId = response.itemId,
            itemTitle = response.itemTitle,
            posterUrl = response.posterUrl,
            state = state,
            createdBy = member(response.createdBy),
            seats = response.seats.mapNotNull(::seat),
            durationSeconds = response.durationSeconds,
            recentChat = response.recentChat.mapNotNull(::chatMessage)
                .sortedBy { it.id }
                .takeLast(blue.mariner.mariner.core.playback.party.PartyChatPolicy.MAX_HISTORY),
            transport = response.transport?.let(::transport)
        )
    }

    fun member(response: PartyMemberDto): PartyMember = PartyMember(
        userId = response.userId,
        displayName = response.displayName,
        avatarKey = response.avatarKey
    )

    fun seat(response: PartySeatDto): PartySeat? {
        if (response.userId.isBlank()) return null
        return PartySeat(
            userId = response.userId,
            displayName = response.displayName,
            ready = response.ready,
            connected = response.connected,
            avatarKey = response.avatarKey
        )
    }

    fun chatMessage(response: PartyChatMessageDto): PartyChatMessage? {
        val kind = PartyChatKind.fromWire(response.kind) ?: return null
        if (response.userId.isBlank()) return null
        return PartyChatMessage(
            id = response.id,
            kind = kind,
            userId = response.userId,
            displayName = response.displayName,
            body = response.body,
            avatarKey = response.avatarKey
        )
    }

    fun session(response: PartySessionDto): PartySessionInfo = PartySessionInfo(
        sessionId = response.sessionId,
        sessionStartSeconds = response.sessionStartSeconds,
        tierNames = response.tierNames,
        subtitleTrackId = response.subtitleTrackId?.trim()?.takeIf { it.isNotEmpty() }
    )

    fun transport(response: PartyTransportDto): PartyTransport = PartyTransport(
        playing = response.playing,
        positionSeconds = response.positionSeconds,
        pausedBy = response.pausedBy?.let(::member),
        session = response.session?.let(::session)
    )

    fun subtitleTrack(response: SubtitleResponse): PlaybackSubtitleTrack? {
        if (response.id.isBlank() || response.format.isBlank()) return null
        return PlaybackSubtitleTrack(
            id = response.id,
            mediaItemId = response.mediaItemId,
            format = response.format,
            servable = response.servable,
            source = response.source,
            burnable = response.burnable,
            forced = response.forced,
            isDefault = response.isDefault,
            hearingImpaired = response.hearingImpaired,
            language = response.language,
            title = response.title,
            trackIndex = response.trackIndex
        )
    }

    fun controlAction(action: PartyControlAction): ControlAction = when (action) {
        PartyControlAction.Play -> ControlAction.play()
        PartyControlAction.Pause -> ControlAction.pause()
        is PartyControlAction.Seek -> ControlAction.seek(action.positionSeconds)
        is PartyControlAction.SetSubtitle -> ControlAction.setSubtitle(
            action.trackId?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    fun chatRequest(kind: PartyChatKind, body: String): ChatRequest =
        ChatRequest(kind = kind.wireValue, body = body)
}
