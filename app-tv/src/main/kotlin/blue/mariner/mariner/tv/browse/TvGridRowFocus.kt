package blue.mariner.mariner.tv.browse

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/**
 * Moves focus between items in the same visible grid row before the TV shell
 * consumes the toward-rail arrow. Returns false at a row edge so the shell can
 * move focus to the rail.
 */
internal class TvGridRowFocus(private val state: LazyGridState) {
    private val requesters = mutableMapOf<Int, FocusRequester>()

    suspend fun restore(index: Int) {
        // Let the saved viewport lay out before deciding whether the card needs scrolling.
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > index }
        if (state.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            state.scrollToItem(index)
        }
        requesters[index]?.requestFocus()
    }

    fun register(index: Int, requester: FocusRequester) {
        requesters[index] = requester
    }

    fun unregister(index: Int, requester: FocusRequester) {
        if (requesters[index] === requester) requesters.remove(index)
    }

    fun handleHorizontalKey(event: KeyEvent, fromIndex: Int): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val moveLeft = when (event.key) {
            Key.DirectionLeft -> true
            Key.DirectionRight -> false
            else -> return false
        }
        val visible = state.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.index == fromIndex } ?: return false
        val currentCenterX = current.offset.x + current.size.width / 2f
        val neighbor = visible.asSequence()
            .filter { candidate ->
                candidate.index != current.index && candidate.row == current.row
            }
            .mapNotNull { candidate ->
                val centerX = candidate.offset.x + candidate.size.width / 2f
                val onSide = if (moveLeft) centerX < currentCenterX else centerX > currentCenterX
                if (onSide) candidate to abs(centerX - currentCenterX) else null
            }
            .minByOrNull { it.second }
            ?.first
            ?: return false
        val requester = requesters[neighbor.index] ?: return false
        requester.requestFocus()
        return true
    }
}
