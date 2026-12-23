package blue.mariner.mariner.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Owns the scrub gesture state, its idle hold, the single trickplay preview
 * request per scrub update and the seek commit or cancellation.
 */
internal class PlaybackScrubController(private val controls: PlaybackControlsVisibility) {
    var fraction by mutableStateOf<Float?>(null)
        private set

    val isScrubbing: Boolean
        get() = fraction != null

    fun start() {
        controls.hold(PlaybackIdleHolds.Scrub)
        controls.onInteraction()
    }

    fun change(
        value: Float,
        active: Boolean,
        durationMs: Long,
        trickplayAvailable: Boolean,
        onPreviewTrickplay: (Long) -> Unit
    ) {
        if (!active || durationMs <= 0L) return
        val clamped = value.coerceIn(0f, 1f)
        fraction = clamped
        controls.hold(PlaybackIdleHolds.Scrub)
        if (trickplayAvailable) {
            onPreviewTrickplay((clamped * durationMs).toLong())
        }
    }

    fun commit(
        value: Float,
        active: Boolean,
        durationMs: Long,
        onSeek: (Long) -> Unit,
        onClearPreview: () -> Unit
    ) {
        val wasScrubbing = fraction != null
        fraction = null
        controls.release(PlaybackIdleHolds.Scrub)
        if (wasScrubbing && active && durationMs > 0L) {
            controls.onInteraction()
            onClearPreview()
            val clamped = value.coerceIn(0f, 1f)
            val positionMs = (clamped * durationMs).toLong().coerceIn(0L, durationMs)
            onSeek(positionMs)
        } else if (wasScrubbing) {
            onClearPreview()
        }
    }

    fun cancel(previewVisible: Boolean, onClearPreview: () -> Unit) {
        val hadScrub = fraction != null
        fraction = null
        controls.release(PlaybackIdleHolds.Scrub)
        if (hadScrub || previewVisible) {
            if (hadScrub) controls.onInteraction()
            onClearPreview()
        }
    }

    fun reset(previewVisible: Boolean, onClearPreview: () -> Unit) {
        val hadScrub = fraction != null
        fraction = null
        controls.release(PlaybackIdleHolds.Scrub)
        if (hadScrub || previewVisible) {
            onClearPreview()
        }
    }
}
