package blue.mariner.mariner.tv.home

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned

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

internal class TvHomeFocusHandle {
    val requester = FocusRequester()
    val bringIntoView = BringIntoViewRequester()
}

/** Both hero actions and shelf cards register only while placed in the lazy feed. */
@Composable
internal fun Modifier.tvHomeFocusTarget(
    target: TvHomeFocusTarget,
    focus: TvHomeFocus,
    onFocused: (Boolean) -> Unit
): Modifier {
    val handle = remember { TvHomeFocusHandle() }
    DisposableEffect(target, handle) {
        onDispose {
            focus.state.remove(target, handle)
        }
    }
    return onGloballyPositioned { focus.state.place(target, handle) }
        .focusRequester(handle.requester)
        .bringIntoViewRequester(handle.bringIntoView)
        .onFocusChanged {
            onFocused(it.isFocused)
            if (it.isFocused) {
                focus.onGained(target)
            } else if (!it.hasFocus) {
                focus.state.lost(target)
            }
        }
        .onKeyEvent { event -> handleHomeDirectionKey(event, focus.onDirection) }
}

private fun handleHomeDirectionKey(
    event: KeyEvent,
    onDirectionKey: (TvHomeDirection) -> Boolean
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val direction = when (event.key) {
        Key.DirectionLeft -> TvHomeDirection.Left
        Key.DirectionRight -> TvHomeDirection.Right
        Key.DirectionUp -> TvHomeDirection.Up
        Key.DirectionDown -> TvHomeDirection.Down
        else -> return false
    }
    return onDirectionKey(direction)
}
