package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    private sealed interface StartOutcome {
        data class Started(val session: HlsSessionResponse) : StartOutcome

        data class Failed(val error: MarinerError) : StartOutcome

        data object Superseded : StartOutcome
    }

    suspend fun startSession(
        itemId: String,
        startSeconds: Double,
        clientSessionId: String,
        hlsPlan: PlaybackPlan,
        subtitleTrackId: String?,
        isCurrent: () -> Boolean,
        onSessionStarted: (HlsSessionResponse) -> Unit = {},
        onSessionDiscarded: (HlsSessionResponse) -> Unit = {}
    ): HlsSessionResponse {
        var retryIndex = 0
        while (true) {
            if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            // Let an in-flight start response arrive so a session the server created
            // is registered or deleted even when backgrounding or close cancelled us.
            val outcome = withContext(NonCancellable) {
                try {
                    val session = gateway.startHlsSession(
                        itemId = itemId,
                        startSeconds = startSeconds,
                        clientSessionId = clientSessionId,
                        subtitleTrackId = subtitleTrackId,
                        hdr = hlsPlan.requestHdr.takeIf { it }
                    )
                    if (!isCurrent()) {
                        onSessionDiscarded(session)
                        StartOutcome.Superseded
                    } else {
                        onSessionStarted(session)
                        StartOutcome.Started(session)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    StartOutcome.Failed(error)
                }
            }
            when (outcome) {
                is StartOutcome.Started -> return outcome.session
                StartOutcome.Superseded -> throw PlaybackAttemptException.Superseded()
                is StartOutcome.Failed -> {
                    val error = outcome.error
                    val busy = error is MarinerError.Server && error.statusCode == HTTP_BUSY
                    val delayMs = timing.hlsStartRetryDelaysMs.getOrNull(retryIndex)
                    if (!busy || delayMs == null) throw error
                    retryIndex += 1
                    pause(delayMs)
                    if (!isCurrent()) throw PlaybackAttemptException.Superseded()
                }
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
