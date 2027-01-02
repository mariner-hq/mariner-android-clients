package blue.mariner.mariner.tv.discovery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Only advancing remote focus can fetch. Back, layout and duplicate pages cannot chain calls. */
@Composable
internal fun rememberPagePrefetch(
    count: Int,
    enabled: Boolean,
    onLoadMore: () -> Unit
): (Int, Int) -> Unit {
    var previous by rememberSaveable { mutableIntStateOf(0) }
    var requestedCount by rememberSaveable { mutableIntStateOf(-1) }
    return { index, lookAhead ->
        val advancing = index > previous
        previous = index
        if (enabled && advancing && index >= count - lookAhead && requestedCount != count) {
            requestedCount = count
            onLoadMore()
        }
    }
}
