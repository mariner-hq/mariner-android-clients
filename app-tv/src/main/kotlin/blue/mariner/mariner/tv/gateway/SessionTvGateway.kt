package blue.mariner.mariner.tv.gateway

import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.api.MediaRequestResolver
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.playback.toPlaybackMarkersResponse
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/**
 * Production TV gateway wrapping the live authenticated client. Every call
 * captures the active account and rejects a late result after sign-out or an
 * account switch so stale responses cannot be applied to a new session.
 */
class SessionTvGateway(private val sessionGateway: SessionGateway) : TvGateway {
    override suspend fun home(): HomeResponse = fenced { it.home() }

    override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries =
        fenced { it.browse(request) }

    override suspend fun item(id: String): ItemDetail = fenced {
        requireId(id)
        it.item(id)
    }

    override suspend fun show(id: String): ShowDetail = fenced {
        requireId(id)
        it.show(id)
    }

    override suspend fun person(id: String): PersonResponse = fenced {
        requireId(id)
        it.person(id)
    }

    override suspend fun personCredits(
        id: String,
        offset: Long,
        limit: Long
    ): PaginatedLibraryEntries = fenced {
        requireId(id)
        it.personCredits(id, offset, limit)
    }

    override suspend fun season(id: String): SeasonDetail = fenced {
        requireId(id)
        it.season(id)
    }

    override suspend fun seasonItems(id: String, offset: Int?, limit: Int?): PaginatedMediaItems =
        fenced {
            requireId(id)
            it.seasonItems(id, offset, limit)
        }

    override suspend fun search(
        query: String,
        type: String?,
        offset: Int?,
        limit: Int?
    ): SearchResponse = fenced { it.search(query, type, offset, limit) }

    override suspend fun playbackProfile(): PlaybackProfile = fenced {
        PlaybackProfile.from(it.preferences())
    }

    override suspend fun markers(itemId: String) = fenced {
        requireId(itemId)
        it.markers(itemId).toPlaybackMarkersResponse()
    }

    override suspend fun technicalInfo(itemId: String): TechnicalInfoResponse = fenced {
        requireId(itemId)
        it.technicalInfo(itemId)
    }

    override suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse? =
        fenced {
            requireId(itemId)
            it.playbackSync(itemId, launch)
        }

    override suspend fun updatePlaybackSync(
        itemId: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse = fenced {
        requireId(itemId)
        it.updatePlaybackSync(itemId, request)
    }

    override suspend fun playbackState(itemId: String): PlaybackStateResponse? = fenced {
        requireId(itemId)
        it.playbackState(itemId)
    }

    override suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse? = fenced {
        requireId(itemId)
        it.updatePlaybackState(itemId, request)
    }

    override suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?,
        playbackSync: Boolean,
        audioIndex: Long?
    ): HlsSessionResponse = fenced {
        requireId(itemId)
        it.startHlsSession(
            itemId = itemId,
            startSeconds = startSeconds,
            clientSessionId = clientSessionId,
            subtitleTrackId = subtitleTrackId,
            hdr = hdr,
            playbackSync = playbackSync,
            audioIndex = audioIndex
        )
    }

    override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
        fenced {
            requireId(sessionId)
            it.endHlsSession(sessionId, clientSessionId)
        }
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int =
        fenced { it.hlsPlaylistStatus(masterPlaylistUrl) }

    override fun mediaRequests(): MediaRequestResolver {
        val context = requestContext()
        ensureCurrentAccount(context.account)
        return context.client.mediaRequests
    }

    override fun directMediaRequest(
        itemId: String,
        startSeconds: Double?,
        playbackSync: Boolean
    ): PlaybackMediaRequest {
        val context = requestContext()
        ensureCurrentAccount(context.account)
        requireId(itemId)
        val request = call {
            context.client.mediaRequests.streamRequest(
                itemId = itemId,
                startSeconds = startSeconds,
                playbackSync = playbackSync
            )
        }
        return request.toPlaybackMediaRequest(
            mode = PlaybackMode.Direct,
            client = context.client
        )
    }

    override fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest {
        val context = requestContext()
        ensureCurrentAccount(context.account)
        val request = call {
            context.client.mediaRequests.hlsPlaylistRequest(masterPlaylistUrl)
        }
        return request.toPlaybackMediaRequest(
            mode = PlaybackMode.Hls,
            client = context.client
        )
    }

    private inline fun <T> call(block: () -> T): T = try {
        block()
    } catch (error: IllegalArgumentException) {
        throw MarinerError.Decoding(error)
    }

    private suspend fun <T> fenced(block: suspend (MarinerApiClient) -> T): T {
        val context = requestContext()
        val result = try {
            block(context.client)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            throw error
        } catch (error: SerializationException) {
            throw MarinerError.Decoding(error)
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }
        ensureCurrentAccount(context.account)
        return result
    }

    private fun requestContext(): RequestContext {
        val session = sessionGateway.session.value ?: throw MarinerError.Unauthorized()
        val client = sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()
        return RequestContext(TvAccountIdentity.from(session), client)
    }

    private fun ensureCurrentAccount(expected: TvAccountIdentity) {
        val current = sessionGateway.session.value?.let(TvAccountIdentity::from)
        if (current != expected) throw MarinerError.Unauthorized()
    }

    private fun requireId(raw: String) {
        if (!TvServerIds.isValid(raw)) {
            throw MarinerError.Decoding(IllegalArgumentException("Invalid server id"))
        }
    }

    private fun MediaRequest.toPlaybackMediaRequest(
        mode: PlaybackMode,
        client: MarinerApiClient
    ): PlaybackMediaRequest = PlaybackMediaRequest(
        source = PlaybackSource(url = urlString, mode = mode),
        headers = emptyMap(),
        httpClient = client.mediaRequests.mediaHttpClient()
    )

    private data class RequestContext(val account: TvAccountIdentity, val client: MarinerApiClient)
}
