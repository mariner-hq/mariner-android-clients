package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.PlaybackAudioSelection
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackPlanner
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.core.playback.PlaybackResumePlanner
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import kotlinx.coroutines.CancellationException

/** One resolved playback plan with its start position and known duration. */
internal data class ResolvedPlayback(
    val probe: PlaybackProbeSummary?,
    val plan: PlaybackPlan,
    val resumeMs: Long,
    val knownDurationMs: Long,
    val playWhenReady: Boolean,
    val localCopy: OfflineLocalCopy? = null,
    val promptPositionMs: Long? = null
)

/** Loads probe and saved state, then plans Direct or HLS and resumes cleanly. */
internal class PlaybackAttemptResolver(
    private val gateway: PlaybackGateway,
    private val capabilities: PlaybackCapabilities,
    private val progressSync: PlaybackProgressSync
) {
    val audio = PlaybackAudioSelection()

    suspend fun resolve(
        itemId: String,
        fixedStartMs: Long?,
        preferences: PlaybackPreferences,
        isCurrent: () -> Boolean
    ): ResolvedPlayback? {
        val local = resolveLocal(itemId, fixedStartMs, preferences, isCurrent)
        if (local != null || !isCurrent()) return local
        return resolveFresh(itemId, fixedStartMs, preferences, isCurrent)
    }

    private suspend fun resolveFresh(
        itemId: String,
        fixedStartMs: Long?,
        preferences: PlaybackPreferences,
        isCurrent: () -> Boolean
    ): ResolvedPlayback? {
        val info = gateway.technicalInfo(itemId)
        if (!isCurrent()) return null
        val mappedProbe = audio.probe(info)
        val online = progressSync.online ?: throw MarinerError.Unauthorized()
        val savedState = online.prepare(loadResume = fixedStartMs == null)
        if (!isCurrent()) return null
        val durationSeconds = mappedProbe.durationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: savedState?.durationSeconds?.takeIf { it.isFinite() && it > 0.0 }
        val resume = resolveStart(
            fixedStartMs = fixedStartMs,
            savedPositionSeconds = savedState?.positionSeconds ?: 0.0,
            savedCompleted = savedState?.completed ?: false,
            durationSeconds = durationSeconds ?: 0.0,
            preferences = preferences
        )
        return ResolvedPlayback(
            probe = mappedProbe,
            plan = audio.manualPlan ?: PlaybackPlanner.plan(mappedProbe, capabilities),
            resumeMs = resume.startMs,
            knownDurationMs = ((durationSeconds ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L),
            playWhenReady = true,
            promptPositionMs = resume.promptMs
        )
    }

    /**
     * Prefers a verified ready local copy when its file exists, matches the
     * recorded size and has not expired. Local resume is read from local
     * storage only so starting or resuming a local copy makes zero network
     * calls. Rejected expired or missing copies are reconciled for cleanup.
     */
    private suspend fun resolveLocal(
        itemId: String,
        fixedStartMs: Long?,
        preferences: PlaybackPreferences,
        isCurrent: () -> Boolean
    ): ResolvedPlayback? {
        val copy = try {
            gateway.localCopy(itemId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError) {
            null
        } catch (_: RuntimeException) {
            null
        } ?: return null
        if (!isUsableLocalCopy(copy)) {
            reconcileRejectedCopy()
            return null
        }
        if (!isCurrent()) return null
        progressSync.captureLocal(copy.writer)
        val savedState = if (fixedStartMs != null) {
            null
        } else {
            localResume(itemId, copy)
        }
        if (!isCurrent()) return null
        val durationSeconds = savedState?.durationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
        val resume = resolveStart(
            fixedStartMs = fixedStartMs,
            savedPositionSeconds = savedState?.positionSeconds ?: 0.0,
            savedCompleted = savedState?.completed ?: false,
            durationSeconds = durationSeconds ?: 0.0,
            preferences = preferences
        )
        return ResolvedPlayback(
            probe = null,
            plan = PlaybackPlan(
                mode = PlaybackMode.Direct,
                reason = PlaybackReason.DirectSupported
            ),
            resumeMs = resume.startMs,
            knownDurationMs = ((durationSeconds ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L),
            playWhenReady = true,
            localCopy = copy,
            promptPositionMs = resume.promptMs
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

    private fun resolveStart(
        fixedStartMs: Long?,
        savedPositionSeconds: Double,
        savedCompleted: Boolean,
        durationSeconds: Double,
        preferences: PlaybackPreferences
    ): StartDecision {
        if (fixedStartMs != null) {
            return StartDecision(startMs = fixedStartMs.coerceAtLeast(0L), promptMs = null)
        }
        val decision = PlaybackResumePlanner.decide(
            savedPositionSeconds = savedPositionSeconds,
            completed = savedCompleted,
            knownDurationSeconds = durationSeconds,
            preferences = preferences
        )
        val promptMs = decision.promptPositionSeconds
            ?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
        val startMs = if (promptMs != null) {
            promptMs
        } else {
            (decision.startPositionSeconds * 1000.0).toLong().coerceAtLeast(0L)
        }
        return StartDecision(startMs = startMs, promptMs = promptMs)
    }

    private data class StartDecision(val startMs: Long, val promptMs: Long?)

    private suspend fun localResume(
        itemId: String,
        copy: OfflineLocalCopy
    ): OfflineLocalPlaybackState? {
        val fromGateway = try {
            gateway.localResume(itemId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError) {
            null
        } catch (_: RuntimeException) {
            null
        }
        if (fromGateway != null) return fromGateway
        return copy.resume?.let { state ->
            OfflineLocalPlaybackState(
                itemId = state.itemId,
                positionSeconds = state.positionSeconds,
                durationSeconds = state.durationSeconds,
                completed = state.completed,
                updatedAt = state.updatedAt
            )
        }
    }

    private suspend fun reconcileRejectedCopy() {
        try {
            gateway.reconcileLocalCopies()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError) {
            // The online fallback remains available even if cleanup fails.
        } catch (_: RuntimeException) {
            // The online fallback remains available even if cleanup fails.
        }
    }

    private fun isUsableLocalCopy(copy: OfflineLocalCopy): Boolean {
        val now = System.currentTimeMillis()
        if (copy.expiresAt?.let { it <= now } == true) return false
        val file = copy.file
        if (!file.isFile || file.length() <= 0L) return false
        if (copy.sizeBytes > 0L && file.length() != copy.sizeBytes) return false
        return true
    }
}
