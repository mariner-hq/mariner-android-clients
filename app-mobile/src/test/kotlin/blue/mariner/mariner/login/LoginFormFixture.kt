package blue.mariner.mariner.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerTheme

internal fun credentials(serverAddress: String = "https://media.example.com") = LoginUiState(
    serverAddress = serverAddress,
    username = "alex",
    password = "secret"
)

internal class LoginFormFixture(initial: LoginUiState) {
    var state by mutableStateOf(initial)
    var connects = 0
        private set
    var passwordCallbacks = 0
        private set

    @Composable
    fun Content(sessionNotice: String? = null) {
        MarinerTheme {
            LoginScreen(
                state = state,
                sessionNotice = sessionNotice,
                onServerAddressChange = { state = state.withServerAddress(it).clearFeedback() },
                onUsernameChange = { state = state.copy(username = it).clearFeedback() },
                onPasswordChange = {
                    passwordCallbacks += 1
                    state = state.copy(password = it).clearFeedback()
                },
                onConnect = { connects += 1 }
            )
        }
    }
}

internal fun ComposeContentTestRule.showLogin(
    initial: LoginUiState = LoginUiState(),
    sessionNotice: String? = null,
    rtl: Boolean = false
): LoginFormFixture {
    val form = LoginFormFixture(initial)
    setContent {
        val direction = if (rtl) LayoutDirection.Rtl else LocalLayoutDirection.current
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            form.Content(sessionNotice)
        }
    }
    return form
}
