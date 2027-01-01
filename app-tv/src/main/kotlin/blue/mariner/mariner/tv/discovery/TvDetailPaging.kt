package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.focus.FocusRequester

/** Retrace only the distance read below the selected season or episode, even on a short last page. */
internal class TvDetailPaging(private val list: LazyListState) {
    private var distance = 0f

    fun enter(focus: FocusRequester, page: Float) {
        if (focus.requestFocus()) distance = list.dispatchRawDelta(page)
    }

    fun down(page: Float) {
        if (list.canScrollForward) distance += list.dispatchRawDelta(page)
    }

    fun up(page: Float, restore: () -> Unit) {
        val step = minOf(distance, page)
        val consumed = -list.dispatchRawDelta(-step)
        distance -= consumed
        if (distance < 1f || consumed < step || !list.canScrollBackward) restore()
    }
}
