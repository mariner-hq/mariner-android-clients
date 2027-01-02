package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPlan
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts HLS sessions with bounded 503 Busy retries and waits for the server
 * to publish the master playlist, all fenced by the caller's generation.
 *
 * Failed cleanups and starts whose response never arrived can leave the
 * server reader attached under the old client id. Before a later start this
 * launcher reconciles those bounded pending ids inside one total time budget:
 * known sessions retry their scoped DELETE first, failed or unknown entries
 * fall back to a start using the old id on the new request shape, then the
 * fresh playback reader attaches and the temporary old reader is deleted.
 */
internal class PlaybackHlsLauncher(
    private val gateway: PlaybackGateway,
    private val timing: PlaybackTiming,
    private val resources: PlaybackSessionResources,
    private val requestScope: CoroutineScope
) {
    class ActiveHlsSession(val reader: HlsReader, val response: HlsSessionResponse)

    private sealed interface StartOutcome {
        data class Started(val start: ActiveHlsSession) : StartOutcome

        data class Failed(val error: MarinerError) : StartOutcome

        data object Superseded : StartOutcome
    }

    suspend fun startSession(
        itemId: String,
        startSeconds: Double,
        clientSessionId: String,
        hlsPlan: PlaybackPlan,
        subtitleTrackId: String?,
        playbackSync: Boolean = false,
        isCurrent: () -> Boolean
    ): ActiveHlsSession {
        var retryIndex = 0
        while (true) {
            if (!isCurrent()) throw PlaybackAttemptException.Superseded()
            val reconciled = withContext(NonCancellable) {
                reconcilePendingReaders(
                    playbackSync = playbackSync,
                    itemId = itemId,
                    startSeconds = startSeconds,
                    subtitleTrackId = subtitleTrackId,
                    plan = hlsPlan,
                    isCurrent = isCurrent,
                    excludeClientSessionId = clientSessionId,
                    includeInFlight = retryIndex > 0
                )
            }
            try {
                if (!isCurrent()) throw PlaybackAttemptException.Superseded()
                val startToken = resources.markStartInFlight(clientSessionId)
                val outcome = withContext(NonCancellable) {
                    var keepPending = false
                    try {
                        val deferred = launchStartRequest(
                            playbackSync = playbackSync,
                            itemId = itemId,
                            startSeconds = startSeconds,
                            clientSessionId = clientSessionId,
                            subtitleTrackId = subtitleTrackId,
                            plan = hlsPlan
                        )
                        val start = awaitStartWithTimeout(
                            deferred = deferred,
                            timeoutMs = timing.hlsStartTimeoutMs
                        )
                        when {
                            start == null -> {
                                resources.markStartUnknown(clientSessionId, startToken)
                                keepPending = true
                                watchLateStart(clientSessionId, startToken, deferred)
                                StartOutcome.Failed(MarinerError.Network(SocketTimeoutException()))
                            }
                            else -> {
                                val reader = start.reader(clientSessionId)
                                if (isCurrent() && resources.attach(reader)) {
                                    StartOutcome.Started(ActiveHlsSession(reader, start.response))
                                } else {
                                    resources.markLateStart(reader, startToken)
                                    StartOutcome.Superseded
                                }
                            }
                        }
                    } catch (error: MarinerError) {
                        if (error is MarinerError.Network || error is MarinerError.Decoding) {
                            resources.markStartUnknown(clientSessionId, startToken)
                            keepPending = true
                        }
                        StartOutcome.Failed(error)
                    } finally {
                        if (!keepPending) {
                            resources.dropPending(clientSessionId, startToken)
                        }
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
            } finally {
                reconciled.forEach { resources.schedulePendingCleanup(it) }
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

    private suspend fun awaitStartWithTimeout(
        deferred: Deferred<PlaybackHlsSessionStart>,
        timeoutMs: Long
    ): PlaybackHlsSessionStart? = withContext(Dispatchers.Default) {
        withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
            deferred.await()
        }
    }

    private fun launchStartRequest(
        playbackSync: Boolean,
        itemId: String,
        startSeconds: Double,
        clientSessionId: String,
        subtitleTrackId: String?,
        plan: PlaybackPlan
    ): Deferred<PlaybackHlsSessionStart> =
        requestScope.async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            gateway.startHlsSessionOwned(
                itemId = itemId,
                startSeconds = startSeconds,
                clientSessionId = clientSessionId,
                subtitleTrackId = subtitleTrackId,
                hdr = plan.requestHdr.takeIf { it },
                audioIndex = plan.audioIndex,
                playbackSync = playbackSync
            )
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchLateStart(
        clientSessionId: String,
        token: Long,
        deferred: Deferred<PlaybackHlsSessionStart>
    ) {
        deferred.invokeOnCompletion { cause ->
            if (cause == null) {
                val start = deferred.getCompleted()
                resources.markLateStart(start.reader(clientSessionId), token)
            }
        }
    }

    private fun PlaybackHlsSessionStart.reader(clientSessionId: String): HlsReader =
        HlsReader(clientSessionId, response.sessionId, cleanup)

    private suspend fun reconcilePendingReaders(
        playbackSync: Boolean,
        itemId: String,
        startSeconds: Double,
        subtitleTrackId: String?,
        plan: PlaybackPlan,
        isCurrent: () -> Boolean,
        excludeClientSessionId: String,
        includeInFlight: Boolean
    ): List<ReconciledReader> {
        val pending = resources.pendingForRecovery(
            includeInFlight = includeInFlight,
            excludeClientSessionId = excludeClientSessionId
        )
        val reconciled = mutableListOf<ReconciledReader>()
        val deadlineNanos = System.nanoTime() +
            timing.hlsStartTimeoutMs.coerceAtLeast(1L) * NANOS_PER_MILLISECOND
        var completed = false
        try {
            for (entry in pending) {
                if (!isCurrent() || remainingMs(deadlineNanos) <= 0L) break
                val claimToken = resources.claimPending(
                    entry.clientSessionId,
                    entry.token
                ) ?: continue
                var claimOpen = true
                try {
                    val reader = entry.reader
                    if (reader != null) {
                        val remaining = remainingMs(deadlineNanos)
                        if (remaining <= 0L) break
                        val outcome = reader.delete(
                            minOf(timing.hlsDeleteTimeoutMs.coerceAtLeast(1L), remaining)
                        )
                        when (outcome) {
                            HlsCleanupOutcome.Settled -> {
                                resources.dropPending(entry.clientSessionId, claimToken)
                                claimOpen = false
                                continue
                            }
                            HlsCleanupOutcome.Revoked -> {
                                resources.dropPending(entry.clientSessionId, claimToken)
                                claimOpen = false
                                if (!isCurrent()) {
                                    throw PlaybackAttemptException.Superseded()
                                }
                                throw MarinerError.Unauthorized()
                            }
                            HlsCleanupOutcome.Failed -> Unit
                        }
                        if (!isCurrent()) break
                        if (!resources.isPendingTokenCurrent(
                                entry.clientSessionId,
                                claimToken
                            )
                        ) {
                            claimOpen = false
                            continue
                        }
                    }
                    val remaining = remainingMs(deadlineNanos)
                    if (remaining <= 0L) break
                    if (!isCurrent()) break
                    val deferred = launchStartRequest(
                        playbackSync = playbackSync,
                        itemId = itemId,
                        startSeconds = startSeconds,
                        clientSessionId = entry.clientSessionId,
                        subtitleTrackId = subtitleTrackId,
                        plan = plan
                    )
                    val start = try {
                        awaitStartWithTimeout(deferred, remaining)
                    } catch (error: MarinerError) {
                        if (error is MarinerError.Unauthorized) {
                            resources.dropPending(entry.clientSessionId, claimToken)
                            claimOpen = false
                            if (!isCurrent()) {
                                throw PlaybackAttemptException.Superseded()
                            }
                            throw error
                        }
                        // Other typed failures keep this pending entry for a later start.
                        if (!isCurrent()) {
                            throw PlaybackAttemptException.Superseded()
                        }
                        continue
                    }
                    when {
                        start == null -> {
                            resources.markStartUnknown(entry.clientSessionId, claimToken)
                            claimOpen = false
                            watchLateStart(entry.clientSessionId, claimToken, deferred)
                            if (!isCurrent()) break
                        }
                        else -> {
                            reconciled += ReconciledReader(
                                claimToken,
                                start.reader(entry.clientSessionId)
                            )
                            claimOpen = false
                            if (!isCurrent()) break
                        }
                    }
                } finally {
                    if (claimOpen) {
                        resources.markStartUnknown(entry.clientSessionId, claimToken)
                    }
                }
            }
            completed = true
            return reconciled
        } finally {
            if (!completed) {
                reconciled.forEach { resources.schedulePendingCleanup(it) }
            }
        }
    }

    private fun remainingMs(deadlineNanos: Long): Long =
        ((deadlineNanos - System.nanoTime()) / NANOS_PER_MILLISECOND).coerceAtLeast(0L)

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
