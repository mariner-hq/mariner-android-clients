package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackAudioSelection
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackPlanner
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.tv.gateway.TvGateway
import kotlinx.coroutines.withTimeoutOrNull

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
    private val capabilities: PlaybackCapabilities,
    private val progressSync: TvPlaybackProgressSync
) {
    val audio = PlaybackAudioSelection()

    fun directRequest(itemId: String, resumeMs: Long): PlaybackMediaRequest = mediaRequest {
        val seconds = (resumeMs / 1000.0).takeIf { it > 0.0 }
        val sync = progressSync.online?.readOnlyTransport == true
        gateway.directMediaRequest(itemId, seconds, sync)
    }

    fun hlsRequest(playlist: String): PlaybackMediaRequest = mediaRequest {
        gateway.hlsMediaRequest(playlist)
    }

    private inline fun mediaRequest(create: () -> PlaybackMediaRequest): PlaybackMediaRequest =
        try {
            create()
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }

    suspend fun resolveFresh(
        itemId: String,
        fixedStartMs: Long? = null,
        isCurrent: () -> Boolean
    ): TvResolvedPlayback? {
        val info = gateway.technicalInfo(itemId)
        if (!isCurrent()) return null
        val probe = audio.probe(info)
        val online = progressSync.online ?: throw MarinerError.Unauthorized()
        val savedState = online.prepare(loadResume = fixedStartMs == null)
        if (!isCurrent()) return null
        if (progressSync.profile == null) {
            val profile = try {
                withTimeoutOrNull(2_000L) { gateway.playbackProfile() }
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) throw error
                null
            }
            if (!isCurrent()) return null
            progressSync.profile = profile ?: PlaybackProfile()
        }
        val durationSeconds = probe.durationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: savedState?.durationSeconds?.takeIf { it.isFinite() && it > 0.0 }
        val resumeMs = fixedStartMs ?: (
            PlaybackPlanner.resumePosition(
                positionSeconds = savedState?.positionSeconds ?: 0.0,
                completed = savedState?.completed ?: false,
                knownDurationSeconds = durationSeconds
            ) * 1000.0
            ).toLong()
        return TvResolvedPlayback(
            probe = probe,
            plan = audio.manualPlan ?: PlaybackPlanner.plan(probe, capabilities),
            resumeMs = resumeMs.coerceAtLeast(0L),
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
