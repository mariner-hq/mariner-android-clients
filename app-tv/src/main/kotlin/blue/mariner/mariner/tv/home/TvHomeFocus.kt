package blue.mariner.mariner.tv.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

internal fun Modifier.tvHomeRefreshTarget(
    focusRequester: FocusRequester,
    tracker: TvHomeFocusTracker,
    onDirectionDown: () -> Boolean
): Modifier = focusRequester(focusRequester)
    .trackHomeFocus(tracker, REFRESH_FOCUS_SOURCE)
    .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
            onDirectionDown()
        } else {
            false
        }
    }
