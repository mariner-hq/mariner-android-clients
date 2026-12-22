package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.session.AccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owns the active player and attempt-scoped HLS reader leases so every
 * reader cleanup targets only the attempt that started it, happens once, and
 * never runs with a different account's client.
 */
internal class PlaybackSessionResources(
    private val gateway: PlaybackGateway,
    private val engine: PlaybackEngine,
    private val clientSessionIdProvider: PlaybackClientSessionIdProvider,
    private val currentAccount: () -> AccountIdentity?,
    private val cleanupScope: CoroutineScope,
    private val timing: PlaybackTiming
) {
    private data class CleanupRequest(
        val sessionId: String,
        val clientSessionId: String,
        val expectedAccount: AccountIdentity?,
        val allowSwitchedAccount: Boolean
    )

    private val lock = Any()
    private var activeHlsLease: HlsSessionLease? = null
    private var playerActive = false
    private var nextLeaseId = 0L

    /** One HLS attempt's reader handle; cleanup is scoped to this lease only. */
    inner class HlsSessionLease internal constructor(
        val id: Long,
        val clientSessionId: String,
        private val expectedAccount: AccountIdentity?
    ) {
        private var sessionId: String? = null
        private var closed = false
        private var cleanupRequested = false

        val isActive: Boolean
            get() = synchronized(lock) {
                !closed && !cleanupRequested && activeHlsLease === this
            }

        fun registerStarted(boundSessionId: String): Boolean = synchronized(lock) {
            if (closed || cleanupRequested) return false
            if (activeHlsLease != null && activeHlsLease !== this) return false
            sessionId = boundSessionId
            activeHlsLease = this
            true
        }

        fun discardLate(boundSessionId: String) {
            val request = synchronized(lock) {
                if (cleanupRequested) return
                sessionId = boundSessionId
                cleanupRequested = true
                closed = true
                if (activeHlsLease === this) activeHlsLease = null
                CleanupRequest(
                    sessionId = boundSessionId,
                    clientSessionId = clientSessionId,
                    expectedAccount = expectedAccount,
                    allowSwitchedAccount = false
                )
            }
            startCleanup(request)
        }

        fun end(allowSwitchedAccount: Boolean = false) {
            val request = synchronized(lock) {
                if (cleanupRequested) return
                val bound = sessionId
                if (bound == null) {
                    closed = true
                    return
                }
                cleanupRequested = true
                closed = true
                if (activeHlsLease === this) activeHlsLease = null
                CleanupRequest(
                    sessionId = bound,
                    clientSessionId = clientSessionId,
                    expectedAccount = expectedAccount,
                    allowSwitchedAccount = allowSwitchedAccount
                )
            }
            startCleanup(request)
        }
    }

    fun beginHlsAttempt(): HlsSessionLease {
        val account = currentAccount()
        val id = synchronized(lock) { ++nextLeaseId }
        return HlsSessionLease(
            id = id,
            clientSessionId = clientSessionIdProvider.newId(),
            expectedAccount = account
        )
    }

    fun endActiveHlsBestEffort(allowSwitchedAccount: Boolean = false) {
        val lease = synchronized(lock) {
            val current = activeHlsLease
            activeHlsLease = null
            current
        }
        lease?.end(allowSwitchedAccount)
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
        if (!request.allowSwitchedAccount && currentAccount() != request.expectedAccount) {
            return
        }
        val fence = request.expectedAccount?.let { account ->
            PlaybackHlsCleanupFence(serverUrl = account.serverUrl, userId = account.userId)
        }
        // Start undispatched so the account check and request launch happen in the
        // same main-thread turn as the teardown decision; the network call suspends.
        cleanupScope.launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            try {
                withTimeoutOrNull(timing.hlsDeleteTimeoutMs.coerceAtLeast(1L)) {
                    endHlsSessionIgnoringTypedFailure(
                        sessionId = request.sessionId,
                        clientSessionId = request.clientSessionId,
                        fence = fence
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            }
        }
    }

    private suspend fun endHlsSessionIgnoringTypedFailure(
        sessionId: String,
        clientSessionId: String,
        fence: PlaybackHlsCleanupFence?
    ) {
        try {
            if (fence != null) {
                gateway.endHlsSessionForAccount(sessionId, clientSessionId, fence)
            } else {
                gateway.endHlsSession(sessionId, clientSessionId)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError) {
            // Best-effort session cleanup; the server idle timeout backstops it.
        } catch (_: RuntimeException) {
            // Best-effort session cleanup; the server idle timeout backstops it.
        }
    }
}
