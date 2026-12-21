package blue.mariner.mariner.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.PortLightMark

@Composable
fun LoginRoute(
    sessionNotice: String? = null,
    onClearSessionNotice: () -> Unit = {},
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    onRetryMaintenanceNotice: () -> Unit = {},
    viewModel: LoginViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LoginScreen(
        state = state,
        sessionNotice = sessionNotice,
        maintenanceNotice = maintenanceNotice,
        onDismissMaintenanceNotice = onDismissMaintenanceNotice,
        onRetryMaintenanceNotice = onRetryMaintenanceNotice,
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
fun LoginScreen(
    state: LoginUiState,
    onServerAddressChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
    sessionNotice: String? = null,
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    onRetryMaintenanceNotice: () -> Unit = {}
) {
    val notice = state.noticeMessage ?: sessionNotice
    val usernameFocusRequester = remember { FocusRequester() }
    val passwordFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget * 2),
            contentDescription = null
        )
        Text(
            text = stringResource(R.string.login_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.login_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(MarinerSpacing.sm))
        MarinerTextField(
            value = state.serverAddress,
            onValueChange = onServerAddressChange,
            label = stringResource(R.string.login_server),
            placeholder = stringResource(R.string.login_serverPlaceholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSubmitting,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            isError = state.errorMessage != null,
            onImeAction = { usernameFocusRequester.requestFocus() }
        )
        if (state.isCleartextRemote) {
            LoginBanner(
                message = stringResource(R.string.login_cleartextWarning),
                accent = MarinerPalette.Warning
            )
        }
        MarinerTextField(
            value = state.username,
            onValueChange = onUsernameChange,
            label = stringResource(R.string.login_username),
            placeholder = stringResource(R.string.login_usernamePlaceholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSubmitting,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            isError = state.errorMessage != null,
            focusRequester = usernameFocusRequester,
            onImeAction = { passwordFocusRequester.requestFocus() }
        )
        MarinerTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.login_password),
            placeholder = stringResource(R.string.login_passwordPlaceholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSubmitting,
            isPassword = true,
            imeAction = ImeAction.Done,
            isError = state.errorMessage != null,
            focusRequester = passwordFocusRequester,
            onImeAction = {
                if (state.canSubmit) {
                    focusManager.clearFocus()
                    onConnect()
                }
            }
        )
        state.errorMessage?.let { message ->
            LoginBanner(message = message, accent = MarinerPalette.Error)
        }
        notice?.let { message ->
            LoginBanner(message = message, accent = MarinerPalette.PortLight)
        }
        maintenanceNotice?.let { message ->
            LoginMaintenanceNotice(
                message = message,
                onDismiss = onDismissMaintenanceNotice,
                onRetry = onRetryMaintenanceNotice
            )
        }
        Spacer(modifier = Modifier.height(MarinerSpacing.xs))
        MarinerPrimaryButton(
            text = stringResource(
                if (state.isSubmitting) R.string.login_connecting else R.string.login_connect
            ),
            onClick = onConnect,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.canSubmit,
            loading = state.isSubmitting
        )
        Spacer(modifier = Modifier.height(MarinerSpacing.sm))
        Text(
            text = stringResource(R.string.login_selfHostedNote),
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LoginMaintenanceNotice(message: String, onDismiss: () -> Unit, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(width = MarinerSpacing.xs / 2, color = MarinerPalette.Warning)
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_dismiss),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_tryAgain),
                    onClick = onRetry,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LoginBanner(message: String, accent: Color) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(width = MarinerSpacing.xs / 2, color = accent)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
            modifier = Modifier.padding(MarinerSpacing.md)
        )
    }
}
