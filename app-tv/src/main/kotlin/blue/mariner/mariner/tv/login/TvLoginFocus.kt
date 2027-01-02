package blue.mariner.mariner.tv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController

/** Remote focus alone never opens the keyboard. Only Center starts an editing session. */
internal class TvLoginFocus(
    initialField: TvLoginField,
    private val keyboard: () -> SoftwareKeyboardController?
) {
    private val fields = TvLoginField.entries.associateWith { FocusRequester() }
    val continueButton = FocusRequester()
    val connectButton = FocusRequester()
    val codeButton = FocusRequester()
    val changeServer = FocusRequester()
    var pending by mutableStateOf<TvLoginField?>(initialField)
    var focused by mutableStateOf<TvLoginField?>(null)
        private set
    var editing by mutableStateOf<TvLoginField?>(null)
        private set

    fun requester(field: TvLoginField) = fields.getValue(field)

    fun edit(field: TvLoginField) {
        editing = field
        keyboard()?.show()
    }

    fun dismiss() {
        editing = null
        keyboard()?.hide()
    }

    // Transfer intent before moving focus so the old field's blur cannot close the IME.
    fun advance(from: TvLoginField, to: TvLoginField) {
        editing = to.takeIf { editing == from }
    }

    fun onFocusChanged(field: TvLoginField, hasFocus: Boolean) {
        if (hasFocus) {
            focused = field
            if (editing != field) dismiss()
        } else if (focused == field) {
            // Ignore the initial unfocused notification from a newly composed field.
            focused = null
            if (editing == field) dismiss()
        }
    }
}

@Composable
internal fun rememberTvLoginFocus(step: TvLoginStep, imeVisible: Boolean): TvLoginFocus {
    val keyboard by rememberUpdatedState(LocalSoftwareKeyboardController.current)
    val focus = remember { TvLoginFocus(step.initialFocus) { keyboard } }
    LaunchedEffect(imeVisible, focus.editing) {
        if (imeVisible && focus.editing == null) keyboard?.hide()
    }
    LaunchedEffect(step, focus.pending) {
        val target = focus.pending ?: return@LaunchedEffect
        if (target.step != step) return@LaunchedEffect
        withFrameNanos { }
        focus.requester(target).requestFocus()
        focus.pending = null
    }
    return focus
}
