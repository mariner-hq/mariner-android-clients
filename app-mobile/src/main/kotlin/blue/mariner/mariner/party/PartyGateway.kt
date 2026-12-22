package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartySummary
import kotlinx.coroutines.flow.Flow

/**
 * App-facing party operations over the authenticated API boundary and the
 * scoped playback transport.
 *
 * Stream ownership: `core:api` performs one SSE HTTP request and decodes
 * frames; the app owns reconnection. [partyEvents] and [viewerEvents] are
 * configured without internal transport retries, so [ViewerEventCoordinator]
 * and [PartyRoomStream] are the only reconnect loops and can never run two
 * concurrent retry policies for the same stream.
 */
interface PartyGateway {
    suspend fun listParties(): List<PartySummary>

    suspend fun createParty(itemId: String): PartyDetail

    suspend fun party(partyId: String): PartyDetail

    suspend fun joinParty(partyId: String): PartyDetail

    suspend fun leaveParty(partyId: String)

    suspend fun setPartyReady(partyId: String, ready: Boolean): PartyDetail

    suspend fun startParty(partyId: String): PartyDetail

    suspend fun sendPartyChat(partyId: String, kind: PartyChatKind, body: String)

    suspend fun controlParty(partyId: String, action: PartyControlAction)

    suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack>

    suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int

    /** Builds the scoped HLS media request for a shared party session master playlist. */
    fun partyHlsMediaRequest(sessionId: String): PlaybackMediaRequest

    /**
     * Room-scoped SSE stream; one collection is one HTTP stream attempt.
     * [lastEventId] is sent as `Last-Event-ID` when resuming after a reconnect.
     */
    fun partyEvents(partyId: String, lastEventId: String? = null): Flow<SseStreamEvent>

    /**
     * Viewer-scoped SSE stream; one collection is one HTTP stream attempt.
     * [lastEventId] is sent as `Last-Event-ID` when resuming after a reconnect.
     */
    fun viewerEvents(lastEventId: String? = null): Flow<SseStreamEvent>
}

/** Verified server paths for shared party HLS sessions. */
object PartyHlsPaths {
    private const val MASTER_PLAYLIST = "master.m3u8"

    /** Server-relative master playlist URL for a party's shared HLS session. */
    fun masterPlaylistUrl(sessionId: String): String =
        "/" + blue.mariner.mariner.core.api.MarinerEndpoint.HlsFile.concretePath(
            sessionId,
            MASTER_PLAYLIST
        )
}
