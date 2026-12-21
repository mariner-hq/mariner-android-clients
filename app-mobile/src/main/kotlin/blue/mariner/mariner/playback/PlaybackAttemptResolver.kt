package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackPlanner
import blue.mariner.mariner.core.playback.PlaybackProbeSummary

/** One resolved playback plan with its start position and known duration. */
internal data class ResolvedPlayback(
    val probe: PlaybackProbeSummary?,
    val plan: PlaybackPlan,
    val resumeMs: Long,
    val knownDurationMs: Long,
    val playWhenReady: Boolean
)

/** Loads probe and saved state, then plans Direct or HLS and resumes cleanly. */
internal class PlaybackAttemptResolver(
    private val gateway: PlaybackGateway,
    private val capabilities: PlaybackCapabilities
) {
    suspend fun resolveFresh(
        itemId: String,
        startAtZero: Boolean = false,
        isCurrent: () -> Boolean
    ): ResolvedPlayback? {
        val info = gateway.technicalInfo(itemId)
        if (!isCurrent()) return null
        val mappedProbe = info.toPlaybackProbeSummary()
        val savedState = if (startAtZero) {
            null
        } else {
            gateway.playbackState(itemId)?.takeIf { it.mediaItemId == itemId }
        }
        if (!isCurrent()) return null
        val durationSeconds = mappedProbe.durationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: savedState?.durationSeconds?.takeIf { it.isFinite() && it > 0.0 }
        val resumeSeconds = if (startAtZero) {
            0.0
        } else {
            savedState?.let {
                PlaybackPlanner.resumePosition(it.positionSeconds, it.completed, durationSeconds)
            } ?: 0.0
        }
        return ResolvedPlayback(
            probe = mappedProbe,
            plan = PlaybackPlanner.plan(mappedProbe, capabilities),
            resumeMs = (resumeSeconds * 1000.0).toLong().coerceAtLeast(0L),
            knownDurationMs = ((durationSeconds ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L),
            playWhenReady = true
        )
    }

    fun resolveFallback(
        cachedProbe: PlaybackProbeSummary?,
        cachedDurationMs: Long,
        positionMs: Long,
        playWhenReady: Boolean
    ): ResolvedPlayback = ResolvedPlayback(
        probe = cachedProbe,
        plan = PlaybackPlanner.fallbackAfterPlaybackError(cachedProbe, capabilities),
        resumeMs = positionMs.coerceAtLeast(0L),
        knownDurationMs = cachedDurationMs,
        playWhenReady = playWhenReady
    )
}
