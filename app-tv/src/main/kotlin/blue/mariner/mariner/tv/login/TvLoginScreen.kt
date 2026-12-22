package blue.mariner.mariner.tv.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvNoticeBanner

@Composable
fun TvLoginRoute(
    sessionNotice: String? = null,
    onClearSessionNotice: () -> Unit = {},
    viewModel: TvLoginViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TvLoginScreen(
        state = state,
        sessionNotice = sessionNotice,
        onServerAddressChange = {
            onClearSessionNotice()
            viewModel.onServerAddressChange(it)
        },
        onUsernameChange = {
            onClearSessionNotice()
            viewModel.onUsernameChange(it)
        },
        onPasswordChange = {
            onClearSessionNotice()
            viewModel.onPasswordChange(it)
        },
        onConnect = viewModel::submit
    )
}

@Composable
fun TvLoginScreen(
    state: TvLoginUiState,
    onServerAddressChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
    sessionNotice: String? = null
) {
    val notice = state.noticeMessage ?: sessionNotice
    val serverFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val connectFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { serverFocus.requestFocus() }
    LaunchedEffect(state.errorMessage) {
        if (state.errorMessage != null && !state.isSubmitting) {
            when {
                state.serverAddress.isBlank() -> serverFocus.requestFocus()
                state.username.isBlank() -> usernameFocus.requestFocus()
                state.password.isEmpty() -> passwordFocus.requestFocus()
                else -> connectFocus.requestFocus()
            }
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MarinerSpacing.xxl, vertical = MarinerSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget * 2),
            contentDescription = null
        )
        Text(
            text = stringResource(R.string.tvLogin_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.tvLogin_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(MarinerSpacing.xs))
        MarinerTextField(
            value = state.serverAddress,
            onValueChange = onServerAddressChange,
            label = stringResource(R.string.tvLogin_server),
            placeholder = stringResource(R.string.tvLogin_serverPlaceholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSubmitting,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            isError = state.errorMessage != null,
            focusRequester = serverFocus,
            onImeAction = { usernameFocus.requestFocus() }
        )
        if (state.isCleartextRemote) {
            TvNoticeBanner(
                message = stringResource(R.string.tvLogin_cleartextWarning),
                accent = MarinerPalette.Warning
            )
        }
        MarinerTextField(
            value = state.username,
            onValueChange = onUsernameChange,
            label = stringResource(R.string.tvLogin_username),
            placeholder = stringResource(R.string.tvLogin_usernamePlaceholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSubmitting,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            isError = state.errorMessage != null,
            focusRequester = usernameFocus,
            onImeAction = { passwordFocus.requestFocus() }
        )
        MarinerTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.tvLogin_password),
            placeholder = stringResource(R.string.tvLogin_passwordPlaceholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSubmitting,
            isPassword = true,
            imeAction = ImeAction.Done,
            isError = state.errorMessage != null,
            focusRequester = passwordFocus,
            onImeAction = {
                if (state.canSubmit) {
                    focusManager.clearFocus()
                    onConnect()
                }
            }
        )
        state.errorMessage?.let { message ->
            TvNoticeBanner(message = message, accent = MarinerPalette.Error)
        }
        notice?.let { message ->
            TvNoticeBanner(message = message, accent = MarinerPalette.PortLight)
        }
        Spacer(modifier = Modifier.height(MarinerSpacing.xs))
        TvActionButton(
            text = stringResource(
                if (state.isSubmitting) R.string.tvLogin_connecting else R.string.tvLogin_connect
            ),
            onClick = {
                focusManager.clearFocus()
                onConnect()
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(connectFocus),
            enabled = state.canSubmit,
            onClickLabel = stringResource(R.string.tvLogin_connect)
        )
        Text(
            text = stringResource(R.string.tvLogin_selfHostedNote),
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
