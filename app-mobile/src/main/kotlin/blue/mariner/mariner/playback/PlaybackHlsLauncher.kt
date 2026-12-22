package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts HLS sessions with bounded 503 Busy retries and waits for the server
 * to publish the master playlist, all fenced by the caller's generation.
 *
 * Failed cleanups and starts whose response never arrived can leave the
 * server reader attached under the old client id. Before a later start this
 * launcher reconciles those bounded pending ids with a start using the old id
 * on the new request shape, so the server detaches the stranded reader, then
 * attaches the fresh playback reader and deletes the temporary reader.
 */
internal class PlaybackHlsLauncher(
    private val gateway: PlaybackGateway,
    private val timing: PlaybackTiming,
    private val resources: PlaybackSessionResources? = null,
    lateScope: CoroutineScope? = null
) {
    private val requestScope: CoroutineScope =
        lateScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private sealed interface StartOutcome {
        data class Started(val start: PlaybackHlsSessionStart) : StartOutcome

        data class Failed(val error: MarinerError) : StartOutcome

        data object Superseded : StartOutcome
    }

    private sealed interface StartRequestResult {
        data class Success(val start: PlaybackHlsSessionStart) : StartRequestResult

        data class Failure(val error: Throwable) : StartRequestResult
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
            val hdr = hlsPlan.requestHdr.takeIf { it }
            val reconciled = withContext(NonCancellable) {
                reconcilePendingReaders(
                    itemId = itemId,
                    startSeconds = startSeconds,
                    subtitleTrackId = subtitleTrackId,
                    hdr = hdr,
                    isCurrent = isCurrent,
                    excludeClientSessionId = clientSessionId,
                    includeInFlight = retryIndex > 0
                )
            }
            val startToken = resources?.markStartInFlight(clientSessionId)
            // The server may create a session even when this attempt is cancelled.
            // Keep the non-cancellable response wait explicit and bounded so a late
            // response can still discard only its own reader without hanging teardown.
            // The request continues in its own scope so a timed-out response can still
            // clean up the exact session it eventually returns.
            val outcome = withContext(NonCancellable) {
                try {
                    val deferred = launchStartRequest(
                        itemId = itemId,
                        startSeconds = startSeconds,
                        clientSessionId = clientSessionId,
                        subtitleTrackId = subtitleTrackId,
                        hdr = hdr
                    )
                    val result = awaitStartWithTimeout(deferred)
                    when (result) {
                        null -> {
                            if (resources != null && startToken != null) {
                                resources.markStartUnknown(clientSessionId, startToken)
                            }
                            watchLateStart(clientSessionId, deferred)
                            StartOutcome.Failed(MarinerError.Network(SocketTimeoutException()))
                        }
                        is StartRequestResult.Success -> {
                            val start = result.start
                            when {
                                !isCurrent() -> {
                                    onSessionDiscarded(start)
                                    StartOutcome.Superseded
                                }
                                else -> {
                                    onSessionStarted(start)
                                    StartOutcome.Started(start)
                                }
                            }
                        }
                        is StartRequestResult.Failure -> {
                            val error = result.error
                            if (error is MarinerError) {
                                if (resources != null && startToken != null) {
                                    if (error is MarinerError.Network ||
                                        error is MarinerError.Decoding
                                    ) {
                                        resources.markStartUnknown(clientSessionId, startToken)
                                    } else {
                                        resources.markStartSettled(clientSessionId, startToken)
                                    }
                                }
                                StartOutcome.Failed(error)
                            } else {
                                if (resources != null && startToken != null) {
                                    resources.markStartSettled(clientSessionId, startToken)
                                }
                                throw error
                            }
                        }
                    }
                } catch (error: MarinerError) {
                    if (resources != null && startToken != null) {
                        resources.markStartSettled(clientSessionId, startToken)
                    }
                    StartOutcome.Failed(error)
                } finally {
                    reconciled.forEach { resources?.schedulePendingCleanup(it) }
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

    private suspend fun <T> awaitStartWithTimeout(deferred: Deferred<T>): T? =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(timing.hlsStartTimeoutMs.coerceAtLeast(1L)) {
                deferred.await()
            }
        }

    private fun launchStartRequest(
        itemId: String,
        startSeconds: Double,
        clientSessionId: String,
        subtitleTrackId: String?,
        hdr: Boolean?
    ): Deferred<StartRequestResult> =
        requestScope.async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            try {
                StartRequestResult.Success(
                    gateway.startHlsSessionOwned(
                        itemId = itemId,
                        startSeconds = startSeconds,
                        clientSessionId = clientSessionId,
                        subtitleTrackId = subtitleTrackId,
                        hdr = hdr
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                StartRequestResult.Failure(error)
            }
        }

    private fun watchLateStart(clientSessionId: String, deferred: Deferred<StartRequestResult>) {
        val recovery = resources ?: return
        requestScope.launch(Dispatchers.Default) {
            val result = try {
                deferred.await()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return@launch
            }
            if (result is StartRequestResult.Success) {
                val start = result.start
                recovery.markLateStart(
                    clientSessionId = clientSessionId,
                    sessionId = start.response.sessionId,
                    cleanup = start.cleanup
                )
            }
        }
    }

    private suspend fun reconcilePendingReaders(
        itemId: String,
        startSeconds: Double,
        subtitleTrackId: String?,
        hdr: Boolean?,
        isCurrent: () -> Boolean,
        excludeClientSessionId: String,
        includeInFlight: Boolean
    ): List<String> {
        val recovery = resources ?: return emptyList()
        val pending = recovery.pendingForRecovery(
            includeInFlight = includeInFlight,
            excludeClientSessionId = excludeClientSessionId
        )
        val reconciled = mutableListOf<String>()
        try {
            for (entry in pending) {
                if (!isCurrent()) break
                if (!recovery.isPendingTokenCurrent(entry.clientSessionId, entry.token)) {
                    continue
                }
                val cleanup = entry.cleanup
                if (cleanup != null && !cleanup.isOwnerCurrent()) {
                    recovery.dropPending(entry.clientSessionId, entry.token)
                    continue
                }
                val deferred = launchStartRequest(
                    itemId = itemId,
                    startSeconds = startSeconds,
                    clientSessionId = entry.clientSessionId,
                    subtitleTrackId = subtitleTrackId,
                    hdr = hdr
                )
                val result = awaitStartWithTimeout(deferred)
                when (result) {
                    null -> watchLateStart(entry.clientSessionId, deferred)
                    is StartRequestResult.Success -> {
                        if (recovery.updateReconciled(
                                entry.clientSessionId,
                                entry.token,
                                result.start
                            )
                        ) {
                            reconciled += entry.clientSessionId
                        } else {
                            recovery.markLateStart(
                                entry.clientSessionId,
                                result.start.response.sessionId,
                                result.start.cleanup
                            )
                        }
                    }
                    is StartRequestResult.Failure -> {
                        val error = result.error
                        if (error is MarinerError.Unauthorized) {
                            recovery.dropPending(entry.clientSessionId, entry.token)
                            throw error
                        }
                        // Keep failed/ambiguous reconciliations bounded to this
                        // pending entry for a later start.
                    }
                }
            }
        } catch (error: Throwable) {
            reconciled.forEach { recovery.schedulePendingCleanup(it) }
            throw error
        }
        return reconciled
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
