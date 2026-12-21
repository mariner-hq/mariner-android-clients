package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Starts HLS sessions with bounded 503 Busy retries and waits for the server
 * to publish the master playlist, all fenced by the caller's generation.
 */
internal class PlaybackHlsLauncher(
    private val gateway: PlaybackGateway,
    private val timing: PlaybackTiming
) {
    suspend fun startSession(
        itemId: String,
        startSeconds: Double,
        clientSessionId: String,
        hlsPlan: PlaybackPlan,
        subtitleTrackId: String?,
        isCurrent: () -> Boolean
    ): HlsSessionResponse {
        var retryIndex = 0
        while (true) {
            if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            try {
                return gateway.startHlsSession(
                    itemId = itemId,
                    startSeconds = startSeconds,
                    clientSessionId = clientSessionId,
                    subtitleTrackId = subtitleTrackId,
                    hdr = hlsPlan.requestHdr.takeIf { it }
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                val busy = error is MarinerError.Server && error.statusCode == HTTP_BUSY
                val delayMs = timing.hlsStartRetryDelaysMs.getOrNull(retryIndex)
                if (!busy || delayMs == null) throw error
                retryIndex += 1
                pause(delayMs)
                if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            }
        }
    }

    suspend fun awaitPlaylistReady(masterPlaylistUrl: String, isCurrent: () -> Boolean) {
        val deadlineNanos = System.nanoTime() +
            timing.hlsPlaylistTimeoutMs * NANOS_PER_MILLISECOND
        while (true) {
            if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            val status = gateway.hlsPlaylistStatus(masterPlaylistUrl)
            if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            when {
                status in HTTP_SUCCESS_RANGE -> return
                status == HTTP_UNAUTHORIZED -> throw MarinerError.Unauthorized()
                status == HTTP_NOT_FOUND || status == HTTP_UNAVAILABLE -> {
                    val remainingMs =
                        (deadlineNanos - System.nanoTime()) / NANOS_PER_MILLISECOND
                    if (remainingMs <= 0L) throw PlaybackAttemptException.PlaylistTimeout()
                    pause(minOf(timing.hlsPlaylistPollIntervalMs, remainingMs))
                }
                else -> throw MarinerError.Server(status)
            }
        }
    }

    private suspend fun pause(delayMs: Long) {
        if (delayMs <= 0L) return
        withContext(Dispatchers.Default) { delay(delayMs) }
    }

    private companion object {
        const val NANOS_PER_MILLISECOND = 1_000_000L
        const val HTTP_BUSY = 503
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_NOT_FOUND = 404
        const val HTTP_UNAVAILABLE = 503
        val HTTP_SUCCESS_RANGE = 200..299
    }
}
