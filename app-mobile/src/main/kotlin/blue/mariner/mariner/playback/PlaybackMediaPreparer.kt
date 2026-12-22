package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration

/**
 * Prepares Direct and HLS engines for one fenced attempt: resolves media
 * requests, waits for HLS playlists, tracks delivered mode and starts
 * collectors only after the engine prepares.
 */
internal class PlaybackMediaPreparer(
    private val gateway: PlaybackGateway,
    private val hlsLauncher: PlaybackHlsLauncher,
    private val resources: PlaybackSessionResources,
    private val timeline: PlaybackTimeline,
    private val engine: PlaybackEngine,
    private val collectors: PlaybackCollectors
) {
    var hdrRequested: Boolean = false
        private set
    var deliveredMode: String? = null
        private set

    fun clearSessionState() {
        hdrRequested = false
        deliveredMode = null
    }

    fun prepareDirect(
        itemId: String,
        startPositionMs: Long,
        resolved: ResolvedPlayback,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>,
        isCurrent: () -> Boolean,
        playWhenReady: () -> Boolean,
        volume: Float = 1f,
        publish: () -> Unit
    ) {
        val startSeconds = (startPositionMs / 1000.0).takeIf { it > 0.0 }
        val request = resolved.localCopy?.let(gateway::localMediaRequest)
            ?: gateway.directMediaRequest(itemId, startSeconds, subtitleConfigurations)
        if (!isCurrent()) return
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.mode = PlaybackMode.Direct
        publish()
        collectors.startEngine(isCurrent)
        resources.prepareEngine(request, startPositionMs, playWhenReady(), volume)
        publish()
        collectors.startTicker(isCurrent)
    }

    suspend fun prepareHls(
        itemId: String,
        startPositionMs: Long,
        hlsPlan: PlaybackPlan,
        subtitleTrackId: String?,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>,
        isCurrent: () -> Boolean,
        playWhenReady: () -> Boolean,
        volume: Float = 1f,
        publish: () -> Unit
    ) {
        val lease = resources.beginHlsAttempt()
        val started = try {
            hlsLauncher.startSession(
                itemId = itemId,
                startSeconds = startPositionMs / 1000.0,
                clientSessionId = lease.clientSessionId,
                hlsPlan = hlsPlan,
                subtitleTrackId = subtitleTrackId,
                isCurrent = isCurrent,
                onSessionStarted = { startedSession ->
                    if (!lease.registerStarted(
                            startedSession.response.sessionId,
                            startedSession.cleanup
                        )
                    ) {
                        lease.discardLate(
                            startedSession.response.sessionId,
                            startedSession.cleanup
                        )
                    }
                },
                onSessionDiscarded = { discarded ->
                    lease.discardLate(discarded.response.sessionId, discarded.cleanup)
                }
            )
        } catch (error: Exception) {
            lease.end()
            throw error
        }
        if (!isCurrent() || !lease.isActive) {
            lease.end()
            return
        }
        try {
            hlsLauncher.awaitPlaylistReady(started.response.masterPlaylistUrl, isCurrent)
        } catch (error: Exception) {
            lease.end()
            throw error
        }
        if (!isCurrent()) {
            lease.end()
            return
        }
        val session = started.response
        timeline.hlsBaseOffsetMs = (session.startSeconds * 1000.0).toLong().coerceAtLeast(0L)
        timeline.hlsSessionDurationMs =
            (session.durationSeconds * 1000.0).toLong().coerceAtLeast(0L)
        if (timeline.hlsSessionDurationMs > 0L) {
            timeline.knownDurationMs = timeline.hlsSessionDurationMs
        }
        hdrRequested = hlsPlan.requestHdr
        deliveredMode = session.deliveredMode
        timeline.mode = PlaybackMode.Hls
        publish()
        val request = gateway.hlsMediaRequest(session.masterPlaylistUrl, subtitleConfigurations)
        if (!isCurrent()) {
            lease.end()
            return
        }
        collectors.startEngine(isCurrent)
        resources.prepareEngine(
            request,
            startPositionMs = 0L,
            playWhenReady = playWhenReady(),
            volume = volume
        )
        publish()
        collectors.startTicker(isCurrent)
    }
}
