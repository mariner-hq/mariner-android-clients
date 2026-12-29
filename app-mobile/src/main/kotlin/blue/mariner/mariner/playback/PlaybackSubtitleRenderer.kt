package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackWebVtt
import blue.mariner.mariner.error.MarinerErrorMessages
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Owns per-item discovery, the active overlay fetch and the track baked into the HLS source. */
internal class PlaybackSubtitleRenderer(
    private val tracks: PlaybackSubtitleSession,
    private val gateway: PlaybackGateway,
    private val scope: CoroutineScope,
    private val timing: PlaybackTiming,
    private val errorMessages: MarinerErrorMessages,
    private val fileFailure: () -> String,
    private val onChanged: () -> Unit,
    private val onUnauthorized: () -> Unit
) {
    private var discovery: Job? = null
    private var overlay: Job? = null
    private var overlayTrack: String? = null
    private var sourceTrack: String? = null
    var pendingChange = false
        private set

    fun reset() {
        discovery?.cancel()
        discovery = null
        sourceTrack = null
        pendingChange = false
        clearOverlay()
    }

    fun discover(itemId: String, force: Boolean, isCurrent: () -> Boolean, onLoaded: () -> Unit) {
        if (!force && discovery?.isActive == true) return
        discovery?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val current = { isActive && isCurrent() }
            tracks.load(itemId, current, force)
            if (current()) onLoaded()
        }
        discovery = job
        job.start()
    }

    fun prepare(
        itemId: String,
        plan: PlaybackSubtitleRenderPlan,
        isCurrent: () -> Boolean
    ): String? {
        sourceTrack = (plan as? PlaybackSubtitleRenderPlan.BurnIn)?.trackId
        update(itemId, plan, isCurrent)
        return sourceTrack
    }

    fun update(itemId: String, plan: PlaybackSubtitleRenderPlan, isCurrent: () -> Boolean) {
        // Off and text overlays also require a new source when pixels include a bitmap track.
        pendingChange = sourceTrack != (plan as? PlaybackSubtitleRenderPlan.BurnIn)?.trackId
        if (plan !is PlaybackSubtitleRenderPlan.Overlay || pendingChange) {
            clearOverlay()
            return
        }
        if (overlayTrack == plan.trackId &&
            (overlay?.isActive == true || tracks.hasOverlayTrack(itemId, plan.trackId))
        ) {
            return
        }
        clearOverlay()
        overlayTrack = plan.trackId
        overlay = scope.launch {
            val result = try {
                withContext(Dispatchers.Default) {
                    withTimeoutOrNull(timing.subtitleVttFetchTimeoutMs) {
                        gateway.fetchSubtitleVtt(
                            itemId = itemId,
                            trackId = plan.trackId,
                            request = plan.request,
                            maxBytes = timing.subtitleVttMaxBytes
                        )
                    }
                }
            } catch (_: MarinerError.Unauthorized) {
                SubtitleVttFetchResult.Unauthorized
            } catch (_: MarinerError) {
                SubtitleVttFetchResult.Failed
            }
            if (!isActive || !isCurrent()) return@launch
            when (result) {
                is SubtitleVttFetchResult.Success -> {
                    val cues =
                        withContext(Dispatchers.Default) { PlaybackWebVtt.parse(result.text) }
                    if (!isActive || !isCurrent()) return@launch
                    tracks.setOverlayCues(itemId, plan.trackId, cues)
                }
                SubtitleVttFetchResult.Unauthorized -> {
                    onUnauthorized()
                    return@launch
                }
                null -> tracks.setOverlayError(
                    itemId,
                    errorMessages.extrasMessage(MarinerError.Network(SocketTimeoutException()))
                )
                else -> tracks.setOverlayError(itemId, fileFailure())
            }
            onChanged()
        }
    }

    private fun clearOverlay() {
        overlay?.cancel()
        overlay = null
        overlayTrack = null
        tracks.clearOverlay()
    }
}
