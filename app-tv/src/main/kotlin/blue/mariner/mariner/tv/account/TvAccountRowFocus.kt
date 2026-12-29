package blue.mariner.mariner.tv.account

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/** Give the previous choice a chance before the shell handles the arrow toward the rail. */
@Composable
internal fun Modifier.accountRowFocus(hasPrevious: Boolean): Modifier {
    if (!hasPrevious) return this
    val manager = LocalFocusManager.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val toward = if (rtl) Key.DirectionRight else Key.DirectionLeft
    return onKeyEvent { event ->
        event.type == KeyEventType.KeyDown &&
            event.key == toward &&
            manager.moveFocus(if (rtl) FocusDirection.Right else FocusDirection.Left)
    }
}
