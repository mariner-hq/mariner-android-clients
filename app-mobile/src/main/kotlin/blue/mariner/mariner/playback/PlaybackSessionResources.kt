package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
        val token: Long,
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
        val cleanupAttempts: Int = 0
    )

    data class PendingReaderSnapshot(
        val token: Long,
        val clientSessionId: String,
        val sessionId: String?,
        val cleanup: PlaybackHlsCleanup?,
        val inFlight: Boolean
    )

    private sealed interface CleanupOutcome {
        data object Settled : CleanupOutcome

        data object Revoked : CleanupOutcome

        data object Failed : CleanupOutcome

        data object Ambiguous : CleanupOutcome
    }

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
                newCleanupRequestLocked(clientSessionId, boundSessionId, cleanup, attempts = 0)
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
                newCleanupRequestLocked(clientSessionId, bound, boundOwner, attempts = 0)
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
            val current = pendingReaders[clientSessionId]
            if (current?.token == token) {
                pendingReaders[clientSessionId] = current.copy(inFlight = false)
            } else if (current == null) {
                putPendingLocked(
                    PendingReader(
                        token = ++nextToken,
                        clientSessionId = clientSessionId,
                        sessionId = null,
                        cleanup = null,
                        inFlight = false
                    )
                )
            }
        }
    }

    fun markLateStart(clientSessionId: String, sessionId: String, cleanup: PlaybackHlsCleanup) {
        val request = synchronized(lock) {
            newCleanupRequestLocked(clientSessionId, sessionId, cleanup, attempts = 0)
        }
        launchCleanup(request)
    }

    fun pendingForRecovery(
        includeInFlight: Boolean,
        excludeClientSessionId: String? = null
    ): List<PendingReaderSnapshot> = synchronized(lock) {
        pendingReaders.values
            .filter { reader ->
                reader.clientSessionId != excludeClientSessionId &&
                    (includeInFlight || !reader.inFlight)
            }
            .map { reader ->
                PendingReaderSnapshot(
                    token = reader.token,
                    clientSessionId = reader.clientSessionId,
                    sessionId = reader.sessionId,
                    cleanup = reader.cleanup,
                    inFlight = reader.inFlight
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

    fun updateReconciled(
        clientSessionId: String,
        token: Long,
        started: PlaybackHlsSessionStart
    ): Boolean = synchronized(lock) {
        val current = pendingReaders[clientSessionId]
        if (current?.token != token) return false
        pendingReaders[clientSessionId] = current.copy(
            sessionId = started.response.sessionId,
            cleanup = started.cleanup,
            inFlight = false
        )
        true
    }

    /**
     * Schedules the DELETE for a pending reader attached by a reconciliation
     * start. This keeps the old client id separate from the active playback
     * reader, so a slow cleanup can only ever detach that old temporary reader.
     */
    fun schedulePendingCleanup(clientSessionId: String): Boolean {
        val request = synchronized(lock) {
            val current = pendingReaders[clientSessionId] ?: return false
            val sessionId = current.sessionId ?: return false
            val cleanup = current.cleanup ?: return false
            newCleanupRequestLocked(clientSessionId, sessionId, cleanup, attempts = 0)
        }
        launchCleanup(request)
        return true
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

    private fun newCleanupRequestLocked(
        clientSessionId: String,
        sessionId: String,
        cleanup: PlaybackHlsCleanup,
        attempts: Int
    ): CleanupRequest {
        val token = ++nextToken
        putPendingLocked(
            PendingReader(
                token = token,
                clientSessionId = clientSessionId,
                sessionId = sessionId,
                cleanup = cleanup,
                inFlight = true,
                cleanupAttempts = attempts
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
        cleanupScope.launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            val outcome = withTimeoutOrNull(timing.hlsDeleteTimeoutMs.coerceAtLeast(1L)) {
                try {
                    request.cleanup.endHlsSession(request.sessionId, request.clientSessionId)
                    CleanupOutcome.Settled
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: MarinerError.Unauthorized) {
                    // The owner was revoked; do not retry with anonymous or replacement
                    // credentials.
                    CleanupOutcome.Revoked
                } catch (error: MarinerError.Server) {
                    if (error.statusCode == HTTP_NOT_FOUND) {
                        CleanupOutcome.Settled
                    } else {
                        CleanupOutcome.Failed
                    }
                } catch (_: MarinerError) {
                    CleanupOutcome.Ambiguous
                } catch (_: RuntimeException) {
                    CleanupOutcome.Ambiguous
                }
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

    private fun completeCleanup(request: CleanupRequest, outcome: CleanupOutcome?) {
        val retry: CleanupRequest? = synchronized(lock) {
            val current = pendingReaders[request.clientSessionId]
            if (current?.token != request.token) return
            when (outcome) {
                CleanupOutcome.Settled, CleanupOutcome.Revoked -> {
                    pendingReaders.remove(request.clientSessionId)
                    null
                }
                // A known failure still left the reader attached; an ambiguous
                // timeout/network failure may apply later on the server. Neither
                // is settled, and neither reuses this client id for a new reader.
                CleanupOutcome.Failed, CleanupOutcome.Ambiguous, null -> {
                    val attempts = current.cleanupAttempts + 1
                    val failed = current.copy(inFlight = false, cleanupAttempts = attempts)
                    putPendingLocked(failed)
                    val active = activeHlsLease
                    val sessionId = failed.sessionId
                    val cleanup = failed.cleanup
                    if (active != null &&
                        active.clientSessionId != failed.clientSessionId &&
                        attempts < MAX_CLEANUP_ATTEMPTS &&
                        sessionId != null &&
                        cleanup != null
                    ) {
                        newCleanupRequestLocked(
                            failed.clientSessionId,
                            sessionId,
                            cleanup,
                            attempts = attempts
                        )
                    } else {
                        null
                    }
                }
            }
        }
        retry?.let(::launchCleanup)
    }

    private companion object {
        const val HTTP_NOT_FOUND = 404
        const val MAX_PENDING_READERS = 4
        const val MAX_CLEANUP_ATTEMPTS = 2
    }
}
