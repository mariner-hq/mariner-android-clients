package blue.mariner.mariner.login

import androidx.compose.runtime.Composable
import blue.mariner.mariner.core.api.ServerAddress

@Composable
internal fun LoginFormFixture(
    state: LoginUiState = LoginUiState(),
    sessionNotice: String? = null,
    onConnect: () -> Unit = {},
    onEdit: (LoginUiState) -> Unit = {}
) {
    LoginScreen(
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
