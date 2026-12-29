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

/** Immutable DELETE target. Never pair a session with a different start's client. */
internal data class HlsReader(
    val clientSessionId: String,
    val sessionId: String,
    val cleanup: PlaybackHlsCleanup
)

/** A temporary reader remains independently owned even if its claim is evicted. */
internal data class ReconciledReader(val token: Long, val reader: HlsReader)

/** Runs one bounded scoped reader cleanup without suppressing unexpected errors. */
internal suspend fun HlsReader.delete(timeoutMs: Long): HlsCleanupOutcome =
    withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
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
    private enum class ReaderState { Starting, Recoverable, Claimed }

    data class PendingReaderSnapshot(
        val token: Long,
        val clientSessionId: String,
        val reader: HlsReader? = null
    )

    private data class PendingReader(val snapshot: PendingReaderSnapshot, val state: ReaderState)

    private val lock = Any()
    private var nextToken = 0L
    private val pendingReaders = LinkedHashMap<String, PendingReader>()
    private var activeReader: HlsReader? = null
    private var playerOwner: Any? = null

    fun newClientSessionId(): String = clientSessionIdProvider.newId()

    /** Only the attached handle may release a superseded preparation. */
    fun attach(reader: HlsReader): Boolean = synchronized(lock) {
        if (activeReader != null) return false
        activeReader = reader
        true
    }

    fun endActiveHlsBestEffort(expected: HlsReader? = null) {
        val (reader, token) = synchronized(lock) {
            val active = activeReader ?: return
            if (expected != null && active !== expected) return
            activeReader = null
            active to trackCleanupLocked(active)
        }
        launchCleanup(reader, token)
    }

    fun releaseAttempt() {
        endActiveHlsBestEffort()
        releasePlayer()
    }

    private fun releasePlayer() {
        if (playerOwner == null) return
        playerOwner = null
        engine.release()
    }

    fun markStartInFlight(clientSessionId: String): Long = synchronized(lock) {
        putPendingLocked(clientSessionId, null, ReaderState.Starting)
    }

    fun dropPending(clientSessionId: String, token: Long) {
        synchronized(lock) {
            if (pendingReaders[clientSessionId]?.snapshot?.token == token) {
                pendingReaders.remove(clientSessionId)
            }
        }
    }

    fun markStartUnknown(clientSessionId: String, token: Long) {
        synchronized(lock) {
            val current = pendingReaders[clientSessionId] ?: return
            if (current.snapshot.token != token) return
            pendingReaders[clientSessionId] = current.copy(state = ReaderState.Recoverable)
        }
    }

    fun markLateStart(reader: HlsReader, token: Long) {
        scheduleCleanup(reader, token, claimed = false)
    }

    fun claimPending(clientSessionId: String, expectedToken: Long): Long? = synchronized(lock) {
        val current = pendingReaders[clientSessionId] ?: return null
        if (current.snapshot.token != expectedToken || current.state == ReaderState.Claimed) {
            return null
        }
        val token = ++nextToken
        pendingReaders[clientSessionId] = PendingReader(
            current.snapshot.copy(token = token),
            ReaderState.Claimed
        )
        token
    }

    fun pendingForRecovery(
        includeInFlight: Boolean,
        excludeClientSessionId: String? = null
    ): List<PendingReaderSnapshot> = synchronized(lock) {
        pendingReaders.values.filter { pending ->
            pending.snapshot.clientSessionId != excludeClientSessionId &&
                pending.state != ReaderState.Claimed &&
                (includeInFlight || pending.state == ReaderState.Recoverable)
        }.map { it.snapshot }
    }

    fun isPendingTokenCurrent(clientSessionId: String, token: Long): Boolean =
        synchronized(lock) { pendingReaders[clientSessionId]?.snapshot?.token == token }

    fun schedulePendingCleanup(reader: ReconciledReader) {
        scheduleCleanup(reader.reader, reader.token, claimed = true)
    }

    // Never resurrect cleared, evicted or replaced entries. Detached readers
    // still get their own bounded DELETE without disturbing the current claim.
    private fun scheduleCleanup(reader: HlsReader, token: Long, claimed: Boolean) {
        val cleanupToken = synchronized(lock) {
            val pending = pendingReaders[reader.clientSessionId]
            if (pending?.snapshot?.token == token &&
                (pending.state == ReaderState.Claimed) == claimed
            ) {
                trackCleanupLocked(reader)
            } else {
                null
            }
        }
        launchCleanup(reader, cleanupToken)
    }

    fun clearPendingRecovery() {
        synchronized(lock) { pendingReaders.clear() }
    }

    fun isPlayerActive(): Boolean = playerOwner != null

    fun prepareEngine(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean,
        volume: Float = 1f
    ) {
        // A synchronous engine callback can release this player and prepare another.
        val owner = Any()
        playerOwner = owner
        try {
            engine.prepare(request, startPositionMs, playWhenReady)
            if (playerOwner === owner) engine.setVolume(volume.coerceIn(0f, 1f))
        } catch (error: RuntimeException) {
            if (playerOwner === owner) releasePlayer()
            throw error
        }
    }

    private fun trackCleanupLocked(reader: HlsReader): Long =
        putPendingLocked(reader.clientSessionId, reader, ReaderState.Claimed)

    private fun putPendingLocked(
        clientSessionId: String,
        reader: HlsReader?,
        state: ReaderState
    ): Long {
        val token = ++nextToken
        pendingReaders.remove(clientSessionId)
        pendingReaders[clientSessionId] = PendingReader(
            PendingReaderSnapshot(token, clientSessionId, reader),
            state
        )
        while (pendingReaders.size > MAX_PENDING_READERS) {
            pendingReaders.remove(pendingReaders.keys.first())
        }
        return token
    }

    private fun launchCleanup(reader: HlsReader, token: Long?) {
        val maxAttempts = if (token == null) DETACHED_CLEANUP_ATTEMPTS else 1
        cleanupScope.launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            repeat(maxAttempts) {
                val outcome = reader.delete(timing.hlsDeleteTimeoutMs)
                if (outcome != HlsCleanupOutcome.Failed) {
                    if (token != null) dropPending(reader.clientSessionId, token)
                    return@launch
                }
            }
            if (token != null) markStartUnknown(reader.clientSessionId, token)
        }
    }

    private companion object {
        const val MAX_PENDING_READERS = 4
        const val DETACHED_CLEANUP_ATTEMPTS = 2
    }
}

private const val HTTP_NOT_FOUND = 404
