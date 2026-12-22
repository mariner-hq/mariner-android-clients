package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamConfig
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.playback.PlaybackGateway
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerializationException

/**
 * Production party gateway over the live authenticated API client plus the
 * scoped playback transport. Every unary operation captures the account
 * identity before the call and rejects a result that arrives after sign-out
 * or an account switch. Tokens stay inside `core:api`.
 */
class SessionPartyGateway(
    private val sessionGateway: SessionGateway,
    private val playbackGateway: PlaybackGateway
) : PartyGateway {
    override suspend fun listParties(): List<PartySummary> = fenced { client ->
        PartyMappers.summaries(client.listParties())
    }

    override suspend fun createParty(itemId: String): PartyDetail = fenced { client ->
        PartyMappers.detail(client.createParty(itemId))
    }

    override suspend fun party(partyId: String): PartyDetail = fenced { client ->
        PartyMappers.detail(client.party(partyId))
    }

    override suspend fun joinParty(partyId: String): PartyDetail = fenced { client ->
        PartyMappers.detail(client.joinParty(partyId))
    }

    override suspend fun leaveParty(partyId: String) = fenced { client ->
        client.leaveParty(partyId)
    }

    override suspend fun setPartyReady(partyId: String, ready: Boolean): PartyDetail =
        fenced { client ->
            PartyMappers.detail(client.setPartyReady(partyId, ready))
        }

    override suspend fun startParty(partyId: String): PartyDetail = fenced { client ->
        PartyMappers.detail(client.startParty(partyId))
    }

    override suspend fun sendPartyChat(partyId: String, kind: PartyChatKind, body: String) =
        fenced { client ->
            client.sendPartyChat(partyId, PartyMappers.chatRequest(kind, body))
        }

    override suspend fun controlParty(partyId: String, action: PartyControlAction) =
        fenced { client ->
            client.controlParty(partyId, PartyMappers.controlAction(action))
        }

    override suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack> = fenced { client ->
        client.subtitles(itemId).mapNotNull(PartyMappers::subtitleTrack)
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int = fenced { _ ->
        playbackGateway.hlsPlaylistStatus(masterPlaylistUrl)
    }

    override fun partyHlsMediaRequest(sessionId: String): PlaybackMediaRequest =
        playbackGateway.hlsMediaRequest(PartyHlsPaths.masterPlaylistUrl(sessionId))

    override fun partyEvents(partyId: String, lastEventId: String?): Flow<SseStreamEvent> {
        val client = authenticatedClient()
        return client.partyEvents(partyId, streamConfig(lastEventId))
    }

    override fun viewerEvents(lastEventId: String?): Flow<SseStreamEvent> {
        val client = authenticatedClient()
        return client.events(streamConfig(lastEventId))
    }

    private fun streamConfig(lastEventId: String?): SseStreamConfig = SINGLE_ATTEMPT_STREAM.copy(
        lastEventId = lastEventId?.trim()?.takeIf { it.isNotEmpty() }
    )

    private suspend fun <T> fenced(block: suspend (MarinerApiClient) -> T): T {
        val session = sessionGateway.session.value ?: throw MarinerError.Unauthorized()
        val account = AccountIdentity.from(session)
        val client = sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()
        val result = try {
            block(client)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            throw error
        } catch (error: SerializationException) {
            throw MarinerError.Decoding(error)
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }
        val current = sessionGateway.session.value?.let(AccountIdentity::from)
        if (current != account) throw MarinerError.Unauthorized()
        return result
    }

    private fun authenticatedClient(): MarinerApiClient =
        sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()

    private companion object {
        /**
         * The app owns reconnect loops for both streams. Disabling the
         * transport retry loop avoids a second reconnect policy running at the
         * same time.
         */
        val SINGLE_ATTEMPT_STREAM = SseStreamConfig(maxReconnectAttempts = 0)
    }
}
