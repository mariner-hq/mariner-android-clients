package blue.mariner.mariner.playback

import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView

/**
 * Hosts the engine's player surface inside Compose through AndroidView and
 * reports the actual rendered video bounds when the surface is a Media3 view.
 */
@Composable
fun PlaybackSurface(
    engine: PlaybackEngine,
    modifier: Modifier = Modifier,
    onVideoBoundsChanged: (Rect?) -> Unit = {}
) {
    val currentOnVideoBoundsChanged = rememberUpdatedState(onVideoBoundsChanged)
    val boundsListener = remember { VideoBoundsListener() }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val view = engine.createSurface(context)
            boundsListener.attach(view) { bounds ->
                currentOnVideoBoundsChanged.value(bounds)
            }
            view
        },
        onRelease = { view ->
            boundsListener.detach(view)
            engine.detachSurface(view)
        }
    )
}

private class VideoBoundsListener {
    private var view: View? = null
    private var layoutListener: View.OnLayoutChangeListener? = null
    private var globalLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var lastBounds: Rect? = null
    private var hasReported = false

    fun attach(target: View, report: (Rect?) -> Unit) {
        detach()
        val update = {
            val bounds = videoBounds(target)
            if (bounds != lastBounds || !hasReported) {
                lastBounds = bounds
                hasReported = true
                report(bounds)
            }
        }
        val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> update() }
        val global = ViewTreeObserver.OnGlobalLayoutListener { update() }
        target.addOnLayoutChangeListener(layout)
        target.viewTreeObserver.addOnGlobalLayoutListener(global)
        view = target
        layoutListener = layout
        globalLayoutListener = global
        target.post(update)
    }

    fun detach(target: View? = null) {
        val current = view ?: return
        if (target != null && target !== current) return
        layoutListener?.let(current::removeOnLayoutChangeListener)
        val observer = current.viewTreeObserver
        if (observer.isAlive) {
            globalLayoutListener?.let(observer::removeOnGlobalLayoutListener)
        }
        view = null
        layoutListener = null
        globalLayoutListener = null
        lastBounds = null
        hasReported = false
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun videoBounds(view: View): Rect? {
        val playerView = view as? PlayerView ?: return null
        val size = playerView.player?.videoSize ?: return null
        if (size.width <= 0 || size.height <= 0) return null
        val video = playerView.videoSurfaceView ?: return null
        if (!video.isShown || video.width <= 0 || video.height <= 0) return null
        val videoLocation = IntArray(2)
        val rootLocation = IntArray(2)
        video.getLocationInWindow(videoLocation)
        view.getLocationInWindow(rootLocation)
        val left = (videoLocation[0] - rootLocation[0]).toFloat()
        val top = (videoLocation[1] - rootLocation[1]).toFloat()
        return Rect(
            left = left,
            top = top,
            right = left + video.width,
            bottom = top + video.height
        )
    }
}
