package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.tv.gateway.TvGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts TV HLS sessions with bounded 503 start retries and polls the scoped
 * master playlist until ready within the configured timeout. Every await is
 * fenced by the caller's generation check.
 */
internal class TvPlaybackHlsLauncher(
    private val gateway: TvGateway,
    private val timing: TvPlaybackTiming
) {
    suspend fun startSession(
        itemId: String,
        startSeconds: Double,
        clientSessionId: String,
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
                    hdr = hlsPlan.requestHdr.takeIf { it }
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                val busy = error is MarinerError.Server && error.statusCode == HTTP_BUSY
                val delayMs = timing.hlsStartRetryDelaysMs.getOrNull(retryIndex)
                if (!busy || delayMs == null) throw error
                retryIndex += 1
                if (delayMs > 0L) delay(delayMs)
                if (!isCurrent()) throw TvPlaybackAttemptException.Superseded()
            }
        }
    }

    suspend fun awaitPlaylistReady(masterPlaylistUrl: String, isCurrent: () -> Boolean) {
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
