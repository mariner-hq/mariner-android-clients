package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackPlan

/**
 * Prepares Direct and HLS engines for one fenced attempt: resolves media
 * requests, waits for HLS playlists, tracks delivered mode and starts
 * collectors only after the engine prepares.
 */
internal class PlaybackMediaPreparer(
    private val gateway: PlaybackGateway,
    private val readOnlyTransport: () -> Boolean,
    private val hlsLauncher: PlaybackHlsLauncher,
    private val resources: PlaybackSessionResources,
    private val timeline: PlaybackTimeline,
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
        isCurrent: () -> Boolean,
        playWhenReady: () -> Boolean,
        volume: Float = 1f,
        publish: () -> Unit
    ) {
        val startSeconds = (startPositionMs / 1000.0).takeIf { it > 0.0 }
        val request = resolved.localCopy?.let(gateway::localMediaRequest)
            ?: gateway.directMediaRequest(
                itemId,
                startSeconds,
                playbackSync = readOnlyTransport()
            )
        prepare(request, startPositionMs, isCurrent, playWhenReady, volume, publish)
    }

    suspend fun prepareHls(
        itemId: String,
        startPositionMs: Long,
        hlsPlan: PlaybackPlan,
        subtitleTrackId: String?,
        isCurrent: () -> Boolean,
        playWhenReady: () -> Boolean,
        volume: Float = 1f,
        publish: () -> Unit
    ) {
        val started = hlsLauncher.startSession(
            itemId = itemId,
            startSeconds = startPositionMs / 1000.0,
            clientSessionId = resources.newClientSessionId(),
            hlsPlan = hlsPlan,
            subtitleTrackId = subtitleTrackId,
            playbackSync = readOnlyTransport(),
            isCurrent = isCurrent
        )
        val session = started.response
        var prepared = false
        try {
            if (!isCurrent()) return
            hlsLauncher.awaitPlaylistReady(session.masterPlaylistUrl, isCurrent)
            if (!isCurrent()) return
            timeline.anchorHls(session.startSeconds, session.durationSeconds)
            hdrRequested = hlsPlan.requestHdr
            deliveredMode = session.deliveredMode
            publish()
            if (!isCurrent()) return
            val request = gateway.hlsMediaRequest(session.masterPlaylistUrl, emptyList())
            prepared = prepare(request, 0L, isCurrent, playWhenReady, volume, publish)
        } finally {
            if (!prepared) resources.endActiveHlsBestEffort(started.reader)
        }
    }

    private fun prepare(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        isCurrent: () -> Boolean,
        playWhenReady: () -> Boolean,
        volume: Float,
        publish: () -> Unit
    ): Boolean {
        if (!isCurrent()) return false
        collectors.startEngine(isCurrent)
        resources.prepareEngine(request, startPositionMs, playWhenReady(), volume)
        if (!isCurrent()) return false
        publish()
        if (!isCurrent()) return false
        collectors.startTicker(isCurrent)
        return true
    }
}
