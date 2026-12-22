package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackPlanner
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.tv.gateway.TvGateway

/** One resolved TV playback plan with start position and known duration. */
internal data class TvResolvedPlayback(
    val probe: PlaybackProbeSummary?,
    val plan: PlaybackPlan,
    val resumeMs: Long,
    val knownDurationMs: Long
)

/** Loads probe/resume state and plans direct or HLS playback. */
internal class TvPlaybackAttemptResolver(
    private val gateway: TvGateway,
    private val capabilities: PlaybackCapabilities
) {
    suspend fun resolveFresh(
        itemId: String,
        startAtZero: Boolean = false,
        fixedStartMs: Long? = null,
        isCurrent: () -> Boolean
    ): TvResolvedPlayback? {
        val info = gateway.technicalInfo(itemId)
        if (!isCurrent()) return null
        val probe = info.toTvPlaybackProbeSummary()
        val savedState = if (startAtZero || fixedStartMs != null) {
            null
        } else {
            gateway.playbackState(itemId)?.takeIf { it.mediaItemId == itemId }
        }
        if (!isCurrent()) return null
        val durationSeconds = probe.durationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: savedState?.durationSeconds?.takeIf { it.isFinite() && it > 0.0 }
        val resumeSeconds = when {
            startAtZero -> 0.0
            fixedStartMs != null -> fixedStartMs.coerceAtLeast(0L) / 1000.0
            else -> PlaybackPlanner.resumePosition(
                positionSeconds = savedState?.positionSeconds ?: 0.0,
                completed = savedState?.completed ?: false,
                knownDurationSeconds = durationSeconds
            )
        }
        return TvResolvedPlayback(
            probe = probe,
            plan = PlaybackPlanner.plan(probe, capabilities),
            resumeMs = (resumeSeconds * 1000.0).toLong().coerceAtLeast(0L),
            knownDurationMs = ((durationSeconds ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
        )
    }

    fun resolveFallback(
        cachedProbe: PlaybackProbeSummary?,
        cachedDurationMs: Long,
        positionMs: Long
    ): TvResolvedPlayback = TvResolvedPlayback(
        probe = cachedProbe,
        plan = PlaybackPlanner.fallbackAfterPlaybackError(cachedProbe, capabilities),
        resumeMs = positionMs.coerceAtLeast(0L),
        knownDurationMs = cachedDurationMs
    )
}
