package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackWebVtt
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Cancels per-item subtitle discovery and VTT rendering jobs. */
internal fun PlaybackSessionController.cancelSubtitleJobs() {
    subtitleDiscoveryJob?.cancel()
    subtitleDiscoveryJob = null
    subtitleVttJob?.cancel()
    subtitleVttJob = null
    subtitleVttToken += 1
    subtitleVttItemId = null
    subtitleVttTrackId = null
    appliedBurnInTrackId = null
    pendingBurnInTrackId = null
    extras.clearSubtitleOverlay()
}

/** Starts subtitle track discovery in the background without blocking playback. */
internal fun PlaybackSessionController.launchSubtitleDiscovery(
    itemId: String,
    isCurrent: () -> Boolean,
    force: Boolean = false
) {
    if (subtitleDiscoveryJob?.isActive == true && !force) return
    subtitleDiscoveryJob?.cancel()
    val epoch = extrasEpoch
    subtitleDiscoveryJob = scope.launch {
        val current = {
            !closed &&
                !localPlayback &&
                currentItemId == itemId &&
                extrasEpoch == epoch &&
                isCurrent()
        }
        extras.loadSubtitles(itemId, current, force)
        if (!current()) return@launch
        val mode = timeline.mode ?: plan?.mode
        val subtitlePlan = extras.subtitleRenderPlan(itemId, mode, current)
        activateSubtitlePlan(itemId, subtitlePlan, current)
        publishState()
    }
}

/** Applies the resolved rendering plan, clearing stale cues and fetching VTT when needed. */
internal fun PlaybackSessionController.activateSubtitlePlan(
    itemId: String,
    plan: PlaybackSubtitleRenderPlan,
    isCurrent: () -> Boolean
) {
    when (plan) {
        is PlaybackSubtitleRenderPlan.Overlay -> syncSubtitleOverlay(itemId, plan, isCurrent)
        PlaybackSubtitleRenderPlan.Off, is PlaybackSubtitleRenderPlan.BurnIn ->
            clearSubtitleOverlayAndFetch(itemId)
    }
}

internal fun PlaybackSessionController.clearSubtitleOverlayAndFetch(itemId: String) {
    subtitleVttJob?.cancel()
    subtitleVttJob = null
    subtitleVttToken += 1
    subtitleVttItemId = null
    subtitleVttTrackId = null
    extras.clearSubtitleOverlay(itemId)
}

private fun PlaybackSessionController.syncSubtitleOverlay(
    itemId: String,
    plan: PlaybackSubtitleRenderPlan.Overlay,
    isCurrent: () -> Boolean
) {
    if (extras.hasSubtitleOverlayTrack(itemId, plan.trackId) &&
        subtitleVttItemId == itemId &&
        subtitleVttTrackId == plan.trackId
    ) {
        return
    }
    if (subtitleVttJob?.isActive == true &&
        subtitleVttItemId == itemId &&
        subtitleVttTrackId == plan.trackId
    ) {
        return
    }
    startSubtitleVttFetch(itemId, plan, isCurrent)
}

private fun PlaybackSessionController.startSubtitleVttFetch(
    itemId: String,
    plan: PlaybackSubtitleRenderPlan.Overlay,
    isCurrent: () -> Boolean
) {
    subtitleVttJob?.cancel()
    val token = ++subtitleVttToken
    subtitleVttItemId = itemId
    subtitleVttTrackId = plan.trackId
    extras.clearSubtitleOverlay(itemId)
    subtitleVttJob = scope.launch {
        val current = {
            !closed &&
                currentItemId == itemId &&
                token == subtitleVttToken &&
                isCurrent()
        }
        val outcome = try {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(timing.subtitleVttFetchTimeoutMs) {
                    playbackGateway.fetchSubtitleVtt(
                        itemId = itemId,
                        trackId = plan.trackId,
                        request = plan.request,
                        maxBytes = timing.subtitleVttMaxBytes
                    )
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError.Unauthorized) {
            if (current()) handleUnauthorizedFailure()
            return@launch
        } catch (_: MarinerError) {
            SubtitleVttFetchResult.Failed
        }
        if (!current()) return@launch
        when (outcome) {
            null -> {
                extras.setSubtitleOverlayError(
                    itemId,
                    errorMessages.extrasMessage(
                        MarinerError.Network(SocketTimeoutException())
                    )
                )
                publishState()
            }
            is SubtitleVttFetchResult.Success -> {
                val cues = PlaybackWebVtt.parse(outcome.text)
                extras.setSubtitleOverlayCues(itemId, plan.trackId, cues)
                publishState()
            }
            SubtitleVttFetchResult.Unauthorized -> {
                handleUnauthorizedFailure()
                return@launch
            }
            SubtitleVttFetchResult.TooLarge,
            SubtitleVttFetchResult.UnsupportedContentType,
            SubtitleVttFetchResult.Missing,
            SubtitleVttFetchResult.Failed -> {
                extras.setSubtitleOverlayError(
                    itemId,
                    context.getString(R.string.playback_subtitlesFileFailed)
                )
                publishState()
            }
        }
    }
}

internal fun PlaybackSessionController.subtitleSelectionFence(itemId: String): () -> Boolean =
    { !closed && currentItemId == itemId }

internal fun PlaybackSessionController.applyPendingSubtitleSelection() {
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val pending = pendingBurnInTrackId ?: return
    pendingBurnInTrackId = null
    val mode = timeline.mode ?: plan?.mode ?: return
    val fence = subtitleSelectionFence(itemId)
    val plan = extras.subtitleRenderPlan(itemId, mode, fence)
    if (plan is PlaybackSubtitleRenderPlan.BurnIn &&
        plan.trackId == pending &&
        plan.trackId != appliedBurnInTrackId
    ) {
        restartForSubtitleChange(itemId)
    } else {
        publishState()
    }
}
