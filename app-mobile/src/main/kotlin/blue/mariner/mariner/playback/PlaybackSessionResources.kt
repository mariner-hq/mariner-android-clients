package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owns the active player and HLS session handles so each player release and
 * HLS end request happens exactly once and stale start responses are ended.
 */
internal class PlaybackSessionResources(
    private val gateway: PlaybackGateway,
    private val engine: PlaybackEngine,
    private val clientSessionId: String,
    private val cleanupScope: CoroutineScope,
    private val timing: PlaybackTiming
) {
    private var activeHlsSessionId: String? = null
    private var playerActive = false

    fun setActiveHlsSession(sessionId: String) {
        activeHlsSessionId = sessionId
    }

    fun takeActiveHlsSession(): String? {
        val sessionId = activeHlsSessionId
        activeHlsSessionId = null
        return sessionId
    }

    fun endActiveHlsBestEffort() {
        takeActiveHlsSession()?.let(::endHlsSessionBestEffort)
    }

    fun endHlsSessionBestEffort(sessionId: String) {
        cleanupScope.launch {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(timing.hlsDeleteTimeoutMs) {
                    endHlsSessionIgnoringTypedFailure(sessionId)
                }
            }
        }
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

    private suspend fun endHlsSessionIgnoringTypedFailure(sessionId: String) {
        try {
            gateway.endHlsSession(sessionId, clientSessionId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError) {
            // Best-effort session cleanup; the server idle timeout backstops it.
        }
    }
}
