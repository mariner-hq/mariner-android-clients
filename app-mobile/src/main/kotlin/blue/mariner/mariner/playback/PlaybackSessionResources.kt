package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class HlsCleanupOutcome {
    Settled,
    Revoked,
    Failed
}

/**
 * Independently owned cleanup handle for a temporary reader attached by a
 * reconciliation start. The cleanup can still run after its pending recovery
 * record is replaced or evicted.
 */
internal data class ReconciledReader(
    val clientSessionId: String,
    val token: Long,
    val sessionId: String,
    val cleanup: PlaybackHlsCleanup
)

/** Runs one bounded scoped reader cleanup without suppressing unexpected errors. */
internal suspend fun attemptHlsCleanup(
    cleanup: PlaybackHlsCleanup,
    sessionId: String,
    clientSessionId: String?,
    timeoutMs: Long
): HlsCleanupOutcome = withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
    try {
        cleanup.endHlsSession(sessionId, clientSessionId)
        HlsCleanupOutcome.Settled
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: MarinerError.Unauthorized) {
        HlsCleanupOutcome.Revoked
    } catch (error: MarinerError.Server) {
        if (error.statusCode == HTTP_NOT_FOUND) {
            HlsCleanupOutcome.Settled
        } else {
            HlsCleanupOutcome.Failed
        }
    } catch (_: MarinerError) {
        HlsCleanupOutcome.Failed
    }
} ?: HlsCleanupOutcome.Failed

/**
 * Owns the active player and attempt-scoped HLS reader leases so every
 * reader cleanup targets only the attempt that started it and the client
 * bound to that start.
 *
 * Server readers are keyed by `(owner, client_session_id)` and a new start
 * with the same client id replaces that client's previous reader. Cleanup
 * failures, timeouts and starts whose response never arrived are therefore
 * tracked as at most a bounded set of unresolved reader ids, reconciled on a
 * later start through the existing start/DELETE contract without ever reusing
 * a potentially in-flight id for a new playback reader.
 */
internal class PlaybackSessionResources(
    private val engine: PlaybackEngine,
    private val clientSessionIdProvider: PlaybackClientSessionIdProvider,
    private val cleanupScope: CoroutineScope,
    private val timing: PlaybackTiming
) {
    private data class CleanupRequest(
        val token: Long?,
        val sessionId: String,
        val clientSessionId: String,
        val cleanup: PlaybackHlsCleanup
    )

    private data class PendingReader(
        val token: Long,
        val clientSessionId: String,
        val sessionId: String?,
        val cleanup: PlaybackHlsCleanup?,
        val inFlight: Boolean,
        val claimed: Boolean = false
    )

    data class PendingReaderSnapshot(
        val token: Long,
        val clientSessionId: String,
        val sessionId: String?,
        val cleanup: PlaybackHlsCleanup?
    )

    private val lock = Any()
    private var nextToken = 0L
    private val pendingReaders = LinkedHashMap<String, PendingReader>()
    private var activeHlsLease: HlsSessionLease? = null
    private var playerActive = false

    /** One HLS attempt's reader handle; cleanup is scoped to this lease only. */
    inner class HlsSessionLease internal constructor(val clientSessionId: String) {
        private var sessionId: String? = null
        private var owner: PlaybackHlsCleanup? = null
        private var closed = false
        private var cleanupRequested = false

        val isActive: Boolean
            get() = synchronized(lock) {
                !closed && !cleanupRequested && activeHlsLease === this
            }

        fun registerStarted(boundSessionId: String, cleanup: PlaybackHlsCleanup): Boolean =
            synchronized(lock) {
                if (closed || cleanupRequested) return false
                if (activeHlsLease != null && activeHlsLease !== this) return false
                sessionId = boundSessionId
                owner = cleanup
                activeHlsLease = this
                pendingReaders.remove(clientSessionId)
                true
            }

        fun discardLate(boundSessionId: String, cleanup: PlaybackHlsCleanup) {
            val request = synchronized(lock) {
                if (cleanupRequested) return
                sessionId = boundSessionId
                owner = cleanup
                cleanupRequested = true
                closed = true
                if (activeHlsLease === this) activeHlsLease = null
                beginCleanupLocked(
                    clientSessionId = clientSessionId,
                    sessionId = boundSessionId,
                    cleanup = cleanup,
                    tracked = true
                )
            }
            launchCleanup(request)
        }

        fun end() {
            val request = synchronized(lock) {
                if (cleanupRequested) return
                val bound = sessionId
                val boundOwner = owner
                if (bound == null || boundOwner == null) {
                    // Never synthesize an unbound DELETE when no owner was bound.
                    closed = true
                    return
                }
                cleanupRequested = true
                closed = true
                if (activeHlsLease === this) activeHlsLease = null
                beginCleanupLocked(
                    clientSessionId = clientSessionId,
                    sessionId = bound,
                    cleanup = boundOwner,
                    tracked = true
                )
            }
            launchCleanup(request)
        }
    }

    fun beginHlsAttempt(): HlsSessionLease =
        HlsSessionLease(clientSessionId = clientSessionIdProvider.newId())

    fun markStartInFlight(clientSessionId: String): Long = synchronized(lock) {
        val token = ++nextToken
        putPendingLocked(
            PendingReader(
                token = token,
                clientSessionId = clientSessionId,
                sessionId = null,
                cleanup = null,
                inFlight = true
            )
        )
        token
    }

    fun markStartSettled(clientSessionId: String, token: Long) {
        synchronized(lock) {
            val current = pendingReaders[clientSessionId]
            if (current?.token == token) pendingReaders.remove(clientSessionId)
        }
    }

    fun markStartUnknown(clientSessionId: String, token: Long) {
        synchronized(lock) {
            val current = pendingReaders[clientSessionId] ?: return
            if (current.token != token) return
            pendingReaders[clientSessionId] = current.copy(inFlight = false)
        }
    }

    fun markLateStart(
        clientSessionId: String,
        token: Long,
        sessionId: String,
        cleanup: PlaybackHlsCleanup
    ) {
        val request = synchronized(lock) {
            val current = pendingReaders[clientSessionId]
            // A late response may only update its own unclaimed pending
            // generation. If the entry was cleared, evicted, replaced by a
            // newer token or claimed by reconciliation, still clean the late
            // reader independently without replacing current ownership.
            val tracked = current != null && current.token == token && !current.claimed
            if (tracked) {
                beginCleanupLocked(
                    clientSessionId = clientSessionId,
                    sessionId = sessionId,
                    cleanup = cleanup,
                    tracked = true
                )
            } else {
                CleanupRequest(
                    token = null,
                    sessionId = sessionId,
                    clientSessionId = clientSessionId,
                    cleanup = cleanup
                )
            }
        }
        launchCleanup(request)
    }

    fun claimPending(clientSessionId: String, expectedToken: Long): Long? = synchronized(lock) {
        val current = pendingReaders[clientSessionId] ?: return null
        if (current.token != expectedToken || current.claimed) return null
        val claimToken = ++nextToken
        pendingReaders[clientSessionId] = current.copy(
            token = claimToken,
            claimed = true
        )
        claimToken
    }

    fun releasePendingClaim(clientSessionId: String, token: Long) {
        synchronized(lock) {
            val current = pendingReaders[clientSessionId] ?: return
            if (current.token != token) return
            pendingReaders[clientSessionId] = current.copy(
                inFlight = false,
                claimed = false
            )
        }
    }

    fun pendingForRecovery(
        includeInFlight: Boolean,
        excludeClientSessionId: String? = null
    ): List<PendingReaderSnapshot> = synchronized(lock) {
        pendingReaders.values
            .filter { reader ->
                reader.clientSessionId != excludeClientSessionId &&
                    !reader.claimed &&
                    (includeInFlight || !reader.inFlight)
            }
            .map { reader ->
                PendingReaderSnapshot(
                    token = reader.token,
                    clientSessionId = reader.clientSessionId,
                    sessionId = reader.sessionId,
                    cleanup = reader.cleanup
                )
            }
    }

    fun isPendingTokenCurrent(clientSessionId: String, token: Long): Boolean =
        synchronized(lock) { pendingReaders[clientSessionId]?.token == token }

    fun dropPending(clientSessionId: String, token: Long) {
        synchronized(lock) {
            val current = pendingReaders[clientSessionId]
            if (current?.token == token) pendingReaders.remove(clientSessionId)
        }
    }

    fun registerReconciledReader(
        clientSessionId: String,
        token: Long,
        started: PlaybackHlsSessionStart
    ): ReconciledReader {
        val sessionId = started.response.sessionId
        synchronized(lock) {
            val current = pendingReaders[clientSessionId]
            if (current?.token == token) {
                pendingReaders[clientSessionId] = current.copy(
                    sessionId = sessionId,
                    cleanup = started.cleanup,
                    inFlight = true,
                    claimed = true
                )
            }
        }
        return ReconciledReader(
            clientSessionId = clientSessionId,
            token = token,
            sessionId = sessionId,
            cleanup = started.cleanup
        )
    }

    /**
     * Schedules the DELETE for a temporary reader attached by a reconciliation
     * start. This keeps the old client id separate from the active playback
     * reader, so a slow cleanup can only ever detach that old temporary reader.
     * The reader handle is owned independently, so cleanup still runs when its
     * pending recovery record was replaced or evicted.
     */
    fun schedulePendingCleanup(reader: ReconciledReader) {
        val request = synchronized(lock) {
            val current = pendingReaders[reader.clientSessionId]
            if (current?.token == reader.token && current.claimed) {
                beginCleanupLocked(
                    clientSessionId = reader.clientSessionId,
                    sessionId = reader.sessionId,
                    cleanup = reader.cleanup,
                    tracked = true
                )
            } else {
                CleanupRequest(
                    token = null,
                    sessionId = reader.sessionId,
                    clientSessionId = reader.clientSessionId,
                    cleanup = reader.cleanup
                )
            }
        }
        launchCleanup(request)
    }

    fun clearPendingRecovery() {
        synchronized(lock) { pendingReaders.clear() }
    }

    fun endActiveHlsBestEffort() {
        val lease = synchronized(lock) {
            val current = activeHlsLease
            activeHlsLease = null
            current
        }
        lease?.end()
    }

    fun isPlayerActive(): Boolean = playerActive

    fun prepareEngine(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean,
        volume: Float = 1f
    ) {
        playerActive = true
        try {
            engine.prepare(request, startPositionMs, playWhenReady)
            engine.setVolume(volume.coerceIn(0f, 1f))
        } catch (error: RuntimeException) {
            playerActive = false
            throw error
        }
    }

    fun releasePlayer() {
        if (!playerActive) return
        playerActive = false
        engine.release()
    }

    private fun beginCleanupLocked(
        clientSessionId: String,
        sessionId: String,
        cleanup: PlaybackHlsCleanup,
        tracked: Boolean
    ): CleanupRequest {
        if (!tracked) {
            return CleanupRequest(
                token = null,
                sessionId = sessionId,
                clientSessionId = clientSessionId,
                cleanup = cleanup
            )
        }
        val token = ++nextToken
        putPendingLocked(
            PendingReader(
                token = token,
                clientSessionId = clientSessionId,
                sessionId = sessionId,
                cleanup = cleanup,
                inFlight = true,
                claimed = true
            )
        )
        return CleanupRequest(
            token = token,
            sessionId = sessionId,
            clientSessionId = clientSessionId,
            cleanup = cleanup
        )
    }

    private fun launchCleanup(request: CleanupRequest) {
        val maxAttempts = if (request.token == null) DETACHED_CLEANUP_ATTEMPTS else 1
        cleanupScope.launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            var outcome = HlsCleanupOutcome.Failed
            var attempt = 0
            while (attempt < maxAttempts) {
                attempt += 1
                outcome = attemptHlsCleanup(
                    cleanup = request.cleanup,
                    sessionId = request.sessionId,
                    clientSessionId = request.clientSessionId,
                    timeoutMs = timing.hlsDeleteTimeoutMs
                )
                if (outcome != HlsCleanupOutcome.Failed) break
            }
            completeCleanup(request, outcome)
        }
    }

    private fun putPendingLocked(reader: PendingReader) {
        pendingReaders.remove(reader.clientSessionId)
        pendingReaders[reader.clientSessionId] = reader
        while (pendingReaders.size > MAX_PENDING_READERS) {
            val oldest = pendingReaders.keys.firstOrNull() ?: break
            pendingReaders.remove(oldest)
        }
    }

    private fun completeCleanup(request: CleanupRequest, outcome: HlsCleanupOutcome) {
        val token = request.token ?: return
        synchronized(lock) {
            val current = pendingReaders[request.clientSessionId] ?: return
            if (current.token != token) return
            when (outcome) {
                HlsCleanupOutcome.Settled, HlsCleanupOutcome.Revoked -> {
                    pendingReaders.remove(request.clientSessionId)
                }
                // A failed or ambiguous cleanup may leave the reader attached.
                // Keep it fenced under its id for a later scoped retry instead
                // of immediately retrying in the background.
                HlsCleanupOutcome.Failed -> {
                    pendingReaders[request.clientSessionId] = current.copy(
                        inFlight = false,
                        claimed = false
                    )
                }
            }
        }
    }

    private companion object {
        const val MAX_PENDING_READERS = 4
        const val DETACHED_CLEANUP_ATTEMPTS = 2
    }
}

private const val HTTP_NOT_FOUND = 404
