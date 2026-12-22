package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owns the active player and attempt-scoped HLS reader leases so every
 * reader cleanup targets only the attempt that started it and the client
 * bound to that start.
 */
internal class PlaybackSessionResources(
    private val engine: PlaybackEngine,
    private val clientSessionIdProvider: PlaybackClientSessionIdProvider,
    private val cleanupScope: CoroutineScope,
    private val timing: PlaybackTiming
) {
    private data class CleanupRequest(
        val sessionId: String,
        val clientSessionId: String,
        val cleanup: PlaybackHlsCleanup
    )

    private val lock = Any()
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
                CleanupRequest(boundSessionId, clientSessionId, cleanup)
            }
            startCleanup(request)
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
                CleanupRequest(bound, clientSessionId, boundOwner)
            }
            startCleanup(request)
        }
    }

    fun beginHlsAttempt(): HlsSessionLease =
        HlsSessionLease(clientSessionId = clientSessionIdProvider.newId())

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

    private fun startCleanup(request: CleanupRequest) {
        cleanupScope.launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(timing.hlsDeleteTimeoutMs.coerceAtLeast(1L)) {
                endHlsSessionIgnoringTypedFailure(
                    sessionId = request.sessionId,
                    clientSessionId = request.clientSessionId,
                    cleanup = request.cleanup
                )
            }
        }
    }

    private suspend fun endHlsSessionIgnoringTypedFailure(
        sessionId: String,
        clientSessionId: String,
        cleanup: PlaybackHlsCleanup
    ) {
        try {
            cleanup.endHlsSession(sessionId, clientSessionId)
        } catch (_: MarinerError) {
            // Best-effort session cleanup; the server idle timeout backstops it.
        }
    }
}
