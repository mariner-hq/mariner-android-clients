package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts HLS sessions with bounded 503 Busy retries and waits for the server
 * to publish the master playlist, all fenced by the caller's generation.
 */
internal class PlaybackHlsLauncher(
    private val gateway: PlaybackGateway,
    private val timing: PlaybackTiming
) {
    private sealed interface StartOutcome {
        data class Started(val start: PlaybackHlsSessionStart) : StartOutcome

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
        onSessionStarted: (PlaybackHlsSessionStart) -> Unit = {},
        onSessionDiscarded: (PlaybackHlsSessionStart) -> Unit = {}
    ): PlaybackHlsSessionStart {
        var retryIndex = 0
        while (true) {
            if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            // The server may create a session even when this attempt is cancelled.
            // Keep the non-cancellable response wait explicit and bounded so a late
            // response can still discard only its own reader without hanging teardown.
            // The async start stays on the caller until it suspends, while the
            // cancellable Retrofit call and its timeout use the default pool; the
            // project's UnconfinedTestDispatcher virtual clock would otherwise fire
            // deferred-start timeouts while tests await real dispatcher conditions.
            val outcome = withContext(NonCancellable) {
                try {
                    val start = coroutineScope {
                        async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                            withTimeoutOrNull(timing.hlsStartTimeoutMs.coerceAtLeast(1L)) {
                                gateway.startHlsSessionOwned(
                                    itemId = itemId,
                                    startSeconds = startSeconds,
                                    clientSessionId = clientSessionId,
                                    subtitleTrackId = subtitleTrackId,
                                    hdr = hlsPlan.requestHdr.takeIf { it }
                                )
                            }
                        }.await()
                    }
                    when {
                        start == null -> {
                            StartOutcome.Failed(MarinerError.Network(SocketTimeoutException()))
                        }
                        !isCurrent() -> {
                            onSessionDiscarded(start)
                            StartOutcome.Superseded
                        }
                        else -> {
                            onSessionStarted(start)
                            StartOutcome.Started(start)
                        }
                    }
                } catch (error: MarinerError) {
                    StartOutcome.Failed(error)
                }
            }
            when (outcome) {
                is StartOutcome.Started -> return outcome.start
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
