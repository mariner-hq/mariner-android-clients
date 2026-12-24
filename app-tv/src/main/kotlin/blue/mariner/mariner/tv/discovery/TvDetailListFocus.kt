package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** Wait for the requested lazy row only. Other rows attaching must not restart restoration. */
internal class TvDetailListFocus(private val listState: LazyListState) {
    private val attached = mutableStateMapOf<String, FocusRequester>()

    @Composable
    fun rememberTarget(id: String): FocusRequester {
        val requester = remember(id) { FocusRequester() }
        DisposableEffect(this, id, requester) {
            attached[id] = requester
            onDispose {
                if (attached[id] === requester) attached.remove(id)
            }
        }
        return requester
    }

    suspend fun request(id: String, index: Int): Boolean {
        awaitTvDetailListLayout(listState)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index && it.size > 0 }) {
            listState.scrollToItem(index)
        }
        val requester = snapshotFlow { attached[id] }.filterNotNull().first()
        return requester.requestFocus()
    }
}

@Composable
internal fun Modifier.detailTarget(
    focus: TvDetailListFocus,
    id: String,
    onFocused: (String) -> Unit
): Modifier = focusRequester(focus.rememberTarget(id)).onFocusChanged {
    if (it.isFocused) onFocused(id)
}
