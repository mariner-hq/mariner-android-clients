package blue.mariner.mariner.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.SoftwareKeyboardController
import blue.mariner.mariner.core.api.ServerAddress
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

@Composable
internal fun TvLoginFormFixture(
    state: TvLoginUiState = TvLoginUiState(),
    sessionNotice: String? = null,
    onConnect: () -> Unit = {},
    onEdit: (TvLoginUiState) -> Unit = {}
) {
    TvLoginScreen(
        state = state,
        sessionNotice = sessionNotice,
        onServerAddressChange = {
            onEdit(
                state.copy(
                    serverAddress = it,
                    isCleartextRemote = ServerAddress.isCleartextRemote(it)
                )
            )
        },
        onUsernameChange = { onEdit(state.copy(username = it)) },
        onPasswordChange = { onEdit(state.copy(password = it)) },
        onConnect = onConnect
    )
}
