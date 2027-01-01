package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Credits are the final lazy rows. Count from the end so synopsis reflow doesn't shift a target. */
internal class TvCreditFocus(
    private val list: LazyListState,
    private val reading: FocusRequester,
    private val scope: CoroutineScope,
    private val selected: MutableState<String?>,
    private val rtl: Boolean,
    val open: ((String) -> Unit)?
) {
    private val targets = TvDetailListFocus(list)
    private var rows = emptyList<List<String?>>()
    private var focused: String? = null
    private var move: Job? = null
    var active by mutableStateOf(false)
        private set

    val restoring get() = selected.value != null && open != null

    fun configure(lines: List<List<String?>>, railFocused: Boolean) {
        rows = lines
        if (railFocused || !restoring || restore()) return
        // The server can remove a credit between process death and a fresh load.
        selected.value = null
        val first = rows.indexOfFirst { row -> row.any { it != null } }
        if (first < 0) {
            reading.requestFocus()
        } else {
            request(first, rows[first].firstNotNullOf { it })
        }
    }

    fun restore(): Boolean {
        val saved = selected.value ?: return false
        val index = rows.indexOfFirst { saved in it }
        if (index < 0) return false
        request(index, saved)
        return true
    }

    fun enter(): Boolean {
        val index = rows.indexOfFirst { line -> line.any { it != null } }
        if (index < 0) return false
        val layout = list.layoutInfo
        val target = layout.totalItemsCount - rows.size + index
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: return false
        if (lastVisible < target) return false
        request(index, rows[index].firstNotNullOf { it })
        return true
    }

    private fun request(row: Int, key: String) {
        move?.cancel()
        move = scope.launch {
            awaitTvDetailListLayout(list)
            targets.request(key, list.layoutInfo.totalItemsCount - rows.size + row)
        }
    }

    @Composable
    fun requester(key: String) = targets.rememberTarget(key)

    fun onFocus(key: String, hasFocus: Boolean) {
        if (hasFocus) {
            focused = key
            active = true
            selected.value = key
        } else if (focused == key) {
            active = false
        }
    }

    /** Let the shell handle the start edge and the clickable surface handle activation. */
    fun handle(key: Key): Boolean {
        val from = focused ?: return false
        val row = rows.indexOfFirst { from in it }
        if (row < 0) return false
        val column = rows[row].indexOf(from)
        val towardStart = if (rtl) Key.DirectionRight else Key.DirectionLeft
        if (key == Key.DirectionLeft || key == Key.DirectionRight) {
            val step = if (key == towardStart) -1 else 1
            var next = column + step
            while (next in rows[row].indices) {
                rows[row][next]?.let {
                    request(row, it)
                    return true
                }
                next += step
            }
            return step > 0
        }
        if (key != Key.DirectionDown && key != Key.DirectionUp) return false
        val step = if (key == Key.DirectionUp) -1 else 1
        var next = row + step
        while (next in rows.indices) {
            val line = rows[next]
            val target = line.getOrNull(column) ?: line.firstNotNullOfOrNull { it }
            if (target != null) {
                request(next, target)
                return true
            }
            next += step
        }
        if (step < 0) {
            selected.value = null
            focused = null
            active = false
            reading.requestFocus()
        }
        return true
    }
}

@Composable
internal fun rememberCreditFocus(list: LazyListState, reading: FocusRequester): TvCreditFocus {
    val selected = rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val open = LocalTvOpenPerson.current
    return remember(list, reading, rtl, open) {
        TvCreditFocus(list, reading, scope, selected, rtl, open)
    }
}

@Composable
internal fun TvCreditFocus.Bind(cast: List<TvCreditUi>, crew: List<TvCreditUi>, columns: Int) {
    if (open == null) return
    val lines = remember(cast, crew, columns) {
        fun section(name: String, entries: List<TvCreditUi>) =
            entries.map { credit -> credit.personId?.let { "$name:$it" } }.chunked(columns)
        section("cast", cast) + section("crew", crew)
    }
    val navigation = LocalTvNavigationFocusScope.current
    LaunchedEffect(this, lines) {
        configure(lines, navigation?.railOwnsDeliberateFocus == true)
    }
}
