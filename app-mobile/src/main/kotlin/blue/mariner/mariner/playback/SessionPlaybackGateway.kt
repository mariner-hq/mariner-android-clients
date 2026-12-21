package blue.mariner.mariner.playback

import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackOkHttpDataSource
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Production playback gateway wrapping the live authenticated API client.
 *
 * The client's scoped [blue.mariner.mariner.core.api.MediaRequestResolver] was
 * built from the current session, so media URLs and headers stay inside core:api
 * and follow the live credential fence on sign-out, expiry and account switch.
 * Header values never leave this boundary except inside [PlaybackMediaRequest].
 */
class SessionPlaybackGateway(
    private val sessionGateway: SessionGateway,
    private val offlineDownloadsGateway: OfflineDownloadsGateway
) : PlaybackGateway {
    override suspend fun technicalInfo(itemId: String): TechnicalInfoResponse =
        authenticatedClient().technicalInfo(itemId)

    override suspend fun playbackState(itemId: String): PlaybackStateResponse? =
        authenticatedClient().playbackState(itemId)

    override suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse? = authenticatedClient().updatePlaybackState(itemId, request)

    override suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?
    ): HlsSessionResponse = authenticatedClient().startHlsSession(
        itemId = itemId,
        startSeconds = startSeconds,
        clientSessionId = clientSessionId,
        subtitleTrackId = subtitleTrackId,
        hdr = hdr
    )

    override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
        authenticatedClient().endHlsSession(sessionId, clientSessionId)
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int =
        authenticatedClient().hlsPlaylistStatus(masterPlaylistUrl)

    override suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack> =
        authenticatedClient().subtitles(itemId).mapNotNull { it.toPlaybackSubtitleTrack() }

    override suspend fun searchSubtitles(itemId: String): List<PlaybackSubtitleCandidate> =
        authenticatedClient().searchSubtitles(itemId)
            .mapNotNull { it.toPlaybackSubtitleCandidate() }

    override suspend fun previewSubtitle(itemId: String, request: SubtitleDownloadRequest): String =
        authenticatedClient().previewSubtitle(itemId, request)

    override suspend fun downloadSubtitle(
        itemId: String,
        request: SubtitleDownloadRequest
    ): PlaybackSubtitleTrack {
        val response = authenticatedClient().downloadSubtitle(itemId, request)
        return response.toPlaybackSubtitleTrack()
            ?: throw MarinerError.Decoding(IllegalArgumentException("Invalid subtitle track"))
    }

    override suspend fun deleteSubtitle(itemId: String, trackId: String) {
        authenticatedClient().deleteSubtitle(itemId, trackId)
    }

    override suspend fun markers(itemId: String): PlaybackMarkersResponse =
        authenticatedClient().markers(itemId).toPlaybackMarkersResponse()

    override suspend fun trickplay(itemId: String): PlaybackTrickplayManifest? {
        val response = try {
            authenticatedClient().trickplay(itemId)
        } catch (error: MarinerError.Server) {
            if (error.statusCode == HTTP_NOT_FOUND) return null
            throw error
        }
        return response.toPlaybackTrickplayManifest()
    }

    override suspend fun nextUp(itemId: String): PlaybackNextUpResult {
        val item = authenticatedClient().nextUp(itemId)
            ?: return PlaybackNextUpResult.None
        return PlaybackNextUpResult.Available(item.toPlaybackNextUpItem())
    }

    override fun subtitleMediaRequest(itemId: String, trackId: String): PlaybackScopedRequest {
        val request = authenticatedClient().mediaRequests.subtitleRequest(itemId, trackId)
        return PlaybackScopedRequest(request.urlString)
    }

    override fun trickplaySpriteMediaRequest(itemId: String): PlaybackScopedRequest {
        val request = authenticatedClient().mediaRequests.trickplaySpriteRequest(itemId)
        return PlaybackScopedRequest(request.urlString)
    }

    override suspend fun fetchTrickplaySprite(
        itemId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): TrickplaySpriteFetchResult {
        if (maxBytes <= 0) return TrickplaySpriteFetchResult.TooLarge
        val client = authenticatedClient()
        val expectedUrl = try {
            client.mediaRequests.trickplaySpriteRequest(itemId).urlString
        } catch (_: IllegalArgumentException) {
            return TrickplaySpriteFetchResult.Failed
        }
        if (request.urlString != expectedUrl) return TrickplaySpriteFetchResult.Failed
        val httpClient = client.mediaRequests.mediaHttpClient()
        return coroutineScope {
            val dataSource = PlaybackOkHttpDataSource(httpClient)
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    closeDataSource(dataSource)
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    readBoundedSprite(dataSource, request.urlString, maxBytes)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } finally {
                watcher.cancel()
                closeDataSource(dataSource)
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private suspend fun readBoundedSprite(
        dataSource: PlaybackOkHttpDataSource,
        url: String,
        maxBytes: Int
    ): TrickplaySpriteFetchResult {
        try {
            dataSource.open(DataSpec(url.toUri()))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            return when (error.responseCode) {
                HTTP_UNAUTHORIZED -> TrickplaySpriteFetchResult.Unauthorized
                HTTP_NOT_FOUND -> TrickplaySpriteFetchResult.Missing
                else -> TrickplaySpriteFetchResult.Failed
            }
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            return TrickplaySpriteFetchResult.Failed
        } catch (_: IllegalArgumentException) {
            return TrickplaySpriteFetchResult.Failed
        }
        val code = dataSource.responseCode
        if (code == HTTP_UNAUTHORIZED) return TrickplaySpriteFetchResult.Unauthorized
        if (code == HTTP_NOT_FOUND) return TrickplaySpriteFetchResult.Missing
        if (code !in HTTP_SUCCESS_RANGE) return TrickplaySpriteFetchResult.Failed
        val contentLength = header(dataSource.responseHeaders, CONTENT_LENGTH_HEADER)
            ?.trim()
            ?.toLongOrNull()
        if (contentLength != null && (contentLength < 0L || contentLength > maxBytes.toLong())) {
            return TrickplaySpriteFetchResult.TooLarge
        }
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = try {
                dataSource.read(buffer, 0, buffer.size)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                return TrickplaySpriteFetchResult.Failed
            }
            if (read == C.RESULT_END_OF_INPUT || read < 0) break
            if (read == 0) continue
            if (output.size().toLong() + read > maxBytes.toLong()) {
                return TrickplaySpriteFetchResult.TooLarge
            }
            output.write(buffer, 0, read)
        }
        return TrickplaySpriteFetchResult.Success(output.toByteArray())
    }

    private fun header(headers: Map<String, List<String>>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.firstOrNull()

    private fun closeDataSource(dataSource: PlaybackOkHttpDataSource) {
        try {
            dataSource.close()
        } catch (_: IOException) {
            // Closing the scoped response must not mask the fetch result.
        }
    }

    override fun directMediaRequest(
        itemId: String,
        startSeconds: Double?,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.streamRequest(
            itemId = itemId,
            startSeconds = startSeconds
        )
        return request.toPlaybackMediaRequest(PlaybackMode.Direct, client, subtitleConfigurations)
    }

    override fun hlsMediaRequest(
        masterPlaylistUrl: String,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.hlsPlaylistRequest(masterPlaylistUrl)
        return request.toPlaybackMediaRequest(PlaybackMode.Hls, client, subtitleConfigurations)
    }

    override suspend fun localCopy(itemId: String): OfflineLocalCopy? {
        val session = sessionGateway.session.value ?: return null
        return offlineDownloadsGateway.localCopy(session, itemId)
    }

    override suspend fun localResume(itemId: String): OfflineLocalPlaybackState? {
        val session = sessionGateway.session.value ?: return null
        return offlineDownloadsGateway.localResume(session, itemId)
    }

    override suspend fun saveLocalResume(
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        expectedAccount: PlaybackLocalAccount?
    ): Boolean {
        val session = sessionGateway.session.value ?: return false
        if (expectedAccount == null) return false
        val active = AccountIdentity.from(session)
        if (active.serverUrl != expectedAccount.serverUrl ||
            active.userId != expectedAccount.userId
        ) {
            return false
        }
        return offlineDownloadsGateway.saveLocalResume(
            session,
            itemId,
            positionSeconds,
            durationSeconds,
            completed
        )
    }

    override suspend fun reconcileLocalCopies() {
        val session = sessionGateway.session.value ?: return
        offlineDownloadsGateway.restoreLocalCatalogue(session)
    }

    override fun localMediaRequest(copy: OfflineLocalCopy): PlaybackMediaRequest =
        PlaybackMediaRequest(
            source = PlaybackSource(
                url = copy.file.toURI().toString(),
                mode = PlaybackMode.Direct
            ),
            headers = emptyMap(),
            httpClient = null
        )

    private fun authenticatedClient(): MarinerApiClient =
        sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()

    private fun MediaRequest.toPlaybackMediaRequest(
        mode: PlaybackMode,
        client: MarinerApiClient,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest = PlaybackMediaRequest(
        source = PlaybackSource(url = urlString, mode = mode),
        headers = emptyMap(),
        httpClient = client.mediaRequests.mediaHttpClient(),
        subtitleConfigurations = subtitleConfigurations
    )

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_NOT_FOUND = 404
        val HTTP_SUCCESS_RANGE = 200..299
        const val CONTENT_LENGTH_HEADER = "Content-Length"
        const val BUFFER_BYTES = 8 * 1024
    }
}
