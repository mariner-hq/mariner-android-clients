package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    private class StartCallTimedOut : Exception()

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
            // The server may create a session even when this attempt is cancelled.
            // Keep the non-cancellable response wait explicit and bounded so a late
            // response can still discard only its own reader without hanging teardown.
            val outcome = withContext(NonCancellable) {
                try {
                    val session = awaitStartOrNull(timing.hlsStartTimeoutMs) {
                        gateway.startHlsSession(
                            itemId = itemId,
                            startSeconds = startSeconds,
                            clientSessionId = clientSessionId,
                            subtitleTrackId = subtitleTrackId,
                            hdr = hlsPlan.requestHdr.takeIf { it }
                        )
                    }
                    when {
                        session == null -> {
                            StartOutcome.Failed(MarinerError.Network(SocketTimeoutException()))
                        }
                        !isCurrent() -> {
                            onSessionDiscarded(session)
                            StartOutcome.Superseded
                        }
                        else -> {
                            onSessionStarted(session)
                            StartOutcome.Started(session)
                        }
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

    /**
     * Runs the start call synchronously on the caller's dispatcher while a
     * real-time timer on [Dispatchers.Default] bounds the non-cancellable wait.
     */
    private suspend fun awaitStartOrNull(
        timeoutMs: Long,
        call: suspend () -> HlsSessionResponse
    ): HlsSessionResponse? = coroutineScope {
        val result = CompletableDeferred<Result<HlsSessionResponse>>()
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                result.complete(Result.success(call()))
            } catch (cancellation: CancellationException) {
                result.complete(Result.failure(cancellation))
            } catch (error: MarinerError) {
                result.complete(Result.failure(error))
            } catch (error: RuntimeException) {
                result.complete(Result.failure(error))
            }
        }
        if (result.isCompleted) return@coroutineScope result.await().getOrThrow()
        val timer = launch(Dispatchers.Default) {
            try {
                delay(timeoutMs.coerceAtLeast(1L))
                result.complete(Result.failure(StartCallTimedOut()))
            } catch (_: CancellationException) {
                // The response arrived before the deadline.
            }
        }
        val outcome = try {
            result.await()
        } finally {
            timer.cancel()
        }
        if (outcome.exceptionOrNull() is StartCallTimedOut) {
            request.cancel()
            null
        } else {
            outcome.getOrThrow()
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
