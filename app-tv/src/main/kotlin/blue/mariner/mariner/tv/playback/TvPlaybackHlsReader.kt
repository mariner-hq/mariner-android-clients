package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One reader per attempt. A busy retry keeps its client ID, but a replacement
 * gets another even when the server returns the same session ID.
 */
internal class TvPlaybackHlsReader(
    private val gateway: TvGateway,
    private val timing: TvPlaybackTiming,
    private val clientSessionId: String,
    private val cleanupScope: CoroutineScope,
    private val readOnlyTransport: Boolean,
    private val accountMatches: () -> Boolean
) {
    private var sessionId: String? = null

    suspend fun open(
        itemId: String,
        resolved: TvResolvedPlayback,
        serverUrl: String?,
        isCurrent: () -> Boolean
    ): HlsSessionResponse {
        val session = startSession(itemId, resolved.resumeMs / 1000.0, resolved.plan, isCurrent)
        sessionId = session.sessionId
        // A non-cooperative start can return after the owner has already closed us.
        if (!isCurrent()) {
            close()
            throw TvPlaybackAttemptException.Superseded()
        }
        validateHlsSession(session, serverUrl)?.let { throw it }
        awaitPlaylistReady(session.masterPlaylistUrl, isCurrent)
        return session
    }

    fun close() {
        val id = sessionId ?: return
        sessionId = null
        if (!TvServerIds.isValid(id)) return
        cleanupScope.launch {
            withTimeoutOrNull(timing.hlsDeleteTimeoutMs.coerceAtLeast(1L)) {
                if (!accountMatches()) return@withTimeoutOrNull
                try {
                    gateway.endHlsSession(id, clientSessionId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: MarinerError) {
                    // Best effort: the server idle timeout backstops cleanup.
                } catch (_: RuntimeException) {
                    // A cleanup failure must not interrupt replacement playback.
                }
            }
        }
    }

    private suspend fun startSession(
        itemId: String,
        startSeconds: Double,
        hlsPlan: PlaybackPlan,
        isCurrent: () -> Boolean
    ): HlsSessionResponse {
        var retryIndex = 0
        while (true) {
            if (!isCurrent()) throw TvPlaybackAttemptException.Superseded()
            try {
                return gateway.startHlsSession(
                    itemId = itemId,
                    startSeconds = startSeconds,
                    clientSessionId = clientSessionId,
                    subtitleTrackId = null,
                    hdr = hlsPlan.requestHdr.takeIf { it },
                    playbackSync = readOnlyTransport,
                    audioIndex = hlsPlan.audioIndex
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                val busy = error is MarinerError.Server && error.statusCode == HTTP_BUSY
                val delayMs = timing.hlsStartRetryDelaysMs.getOrNull(retryIndex)
                if (!busy || delayMs == null) throw error
                retryIndex += 1
                if (delayMs > 0L) delay(delayMs)
            }
        }
    }

    private suspend fun awaitPlaylistReady(masterPlaylistUrl: String, isCurrent: () -> Boolean) {
        val timeoutMs = timing.hlsPlaylistTimeoutMs.coerceAtLeast(1L)
        val ready = withTimeoutOrNull(timeoutMs) {
            var isReady = false
            while (!isReady) {
                if (!isCurrent()) throw TvPlaybackAttemptException.Superseded()
                val status = gateway.hlsPlaylistStatus(masterPlaylistUrl)
                if (!isCurrent()) throw TvPlaybackAttemptException.Superseded()
                when {
                    status in HTTP_SUCCESS_RANGE -> isReady = true
                    status == HTTP_UNAUTHORIZED -> throw MarinerError.Unauthorized()
                    status == HTTP_NOT_FOUND || status == HTTP_UNAVAILABLE -> {
                        delay(timing.hlsPlaylistPollIntervalMs.coerceAtLeast(1L))
                    }
                    else -> throw MarinerError.Server(status)
                }
            }
            isReady
        }
        if (ready != true) throw TvPlaybackAttemptException.PlaylistTimeout()
    }

    private companion object {
        const val HTTP_BUSY = 503
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_NOT_FOUND = 404
        const val HTTP_UNAVAILABLE = 503
        val HTTP_SUCCESS_RANGE = 200..299
    }
}
