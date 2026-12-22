package blue.mariner.mariner.downloads

import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Bridges viewer invalidation hints into Downloads refreshes only while the
 * screen is foregrounded, coalescing a burst into one pending trailing refresh.
 */
internal class DownloadsViewerRefresh(
    private val invalidations: ViewerInvalidationBus,
    private val scope: CoroutineScope
) {
    private var observing = false
    private var active = false
    private var pending = false

    fun onForeground(isLoadActive: () -> Boolean, start: () -> Unit) {
        active = true
        if (!observing) {
            observing = true
            scope.launch {
                invalidations.revision(ViewerInvalidationTarget.Downloads).drop(1).collect {
                    request(isLoadActive, start)
                }
            }
        }
    }

    fun onBackground() {
        active = false
        pending = false
    }

    fun onLoadFinished(start: () -> Unit) {
        if (!pending || !active) return
        pending = false
        start()
    }

    private fun request(isLoadActive: () -> Boolean, start: () -> Unit) {
        if (!active) return
        if (isLoadActive()) {
            pending = true
            return
        }
        start()
    }
}
