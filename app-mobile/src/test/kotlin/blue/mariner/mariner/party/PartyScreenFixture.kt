package blue.mariner.mariner.party

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Rule

internal abstract class PartyScreenFixture {
    @get:Rule
    val composeRule = createComposeRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()

    protected fun setPartyContent(keyboard: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent {
            val mode = if (keyboard) PartyKeyboardMode else LocalInputModeManager.current
            CompositionLocalProvider(LocalInputModeManager provides mode) {
                MarinerTheme(content)
            }
        }
    }
}

internal object PartyKeyboardMode : InputModeManager {
    override val inputMode = InputMode.Keyboard

    override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
}
