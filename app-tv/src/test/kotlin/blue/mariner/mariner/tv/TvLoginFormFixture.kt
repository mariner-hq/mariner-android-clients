package blue.mariner.mariner.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.login.TvLoginScreen
import blue.mariner.mariner.tv.login.TvLoginUiState

internal class RecordingKeyboardController : SoftwareKeyboardController {
    var shows = 0
    var hides = 0

    override fun show() {
        shows += 1
    }

    override fun hide() {
        hides += 1
    }
}

internal val filledLogin = TvLoginUiState(
    serverAddress = "https://media.example.com",
    username = "alex",
    password = "secret"
)

internal class TvLoginFormFixture(initial: TvLoginUiState = TvLoginUiState()) {
    var state by mutableStateOf(initial)
    var connects = 0
        private set

    @Composable
    fun Content(sessionNotice: String? = null) {
        MarinerTheme {
            TvLoginScreen(
                state = state,
                sessionNotice = sessionNotice,
                onServerAddressChange = {
                    state = state.copy(
                        serverAddress = it,
                        errorMessage = null,
                        errorTarget = null,
                        isCleartextRemote = ServerAddress.isCleartextRemote(it)
                    )
                },
                onUsernameChange = { state = state.copy(username = it) },
                onPasswordChange = { state = state.copy(password = it) },
                onConnect = { connects += 1 }
            )
        }
    }
}

internal fun ComposeContentTestRule.setLogin(
    initial: TvLoginUiState = TvLoginUiState(),
    sessionNotice: String? = null,
    keyboard: RecordingKeyboardController? = null,
    back: BackDispatcherFixture? = null,
    direction: LayoutDirection? = null
): TvLoginFormFixture {
    val form = TvLoginFormFixture(initial)
    setContent {
        val overrides = listOfNotNull(
            keyboard?.let { LocalSoftwareKeyboardController provides it },
            back?.let { LocalNavigationEventDispatcherOwner provides it },
            direction?.let { LocalLayoutDirection provides it }
        )
        CompositionLocalProvider(*overrides.toTypedArray()) { form.Content(sessionNotice) }
    }
    waitForIdle()
    return form
}

internal fun ComposeTestRule.loginFields(count: Int) =
    onAllNodes(hasSetTextAction()).assertCountEquals(count)
