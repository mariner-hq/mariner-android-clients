package blue.mariner.mariner.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged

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
        onConnect = viewModel::submit,
        onContinueFromServer = viewModel::onContinueFromServer,
        onReturnToServer = viewModel::onReturnToServer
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
    onRetryMaintenanceNotice: () -> Unit = {},
    onContinueFromServer: () -> Boolean = { LoginFlow.canContinueFromServer(state) },
    onReturnToServer: () -> Unit = {}
) {
    val notice = state.noticeMessage ?: sessionNotice
    val focusManager = LocalFocusManager.current
    val focusRequesters = remember { LoginFocusRequesters() }
    val fieldRequesters = remember { LoginFieldBringIntoViewRequesters() }
    var focusedField by remember { mutableStateOf<LoginField?>(null) }
    var serverEntryRequested by rememberSaveable { mutableStateOf(false) }
    var pendingFocus by remember { mutableStateOf<LoginField?>(null) }
    var lastFailure by remember { mutableStateOf<Pair<String, LoginField?>?>(null) }
    val step = LoginFlow.resolvedStep(state, serverEntryRequested)
    val handleFieldFocusChanged: (LoginField, Boolean) -> Unit = { field, isFocused ->
        if (isFocused) {
            focusedField = field
        } else if (focusedField == field) {
            focusedField = null
        }
    }
    val clearCredentialError = {
        if (LoginFlow.shouldClearCredentialErrorOnReturnToServer(state)) {
            onReturnToServer()
        }
    }

    LaunchedEffect(state.errorMessage, state.failureTarget) {
        val error = state.errorMessage
        val failure = error?.let { it to state.failureTarget }
        val target = if (error != null && !state.isSubmitting) {
            LoginFlow.errorFocusTarget(state)
        } else {
            null
        }
        if (target != null && failure != lastFailure) {
            when (target) {
                LoginField.Server -> {
                    serverEntryRequested = true
                    pendingFocus = LoginField.Server
                }
                LoginField.Username,
                LoginField.Password -> {
                    if (!serverEntryRequested) {
                        if (LoginFlow.canContinueFromServer(state)) {
                            pendingFocus = target
                        } else {
                            serverEntryRequested = true
                            pendingFocus = LoginField.Server
                        }
                    }
                }
            }
        }
        lastFailure = failure
    }

    LaunchedEffect(step, pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        val requester = when (target) {
            LoginField.Server -> {
                if (step == LoginStep.Server) focusRequesters.server else null
            }
            LoginField.Username -> {
                if (step == LoginStep.Credentials) focusRequesters.username else null
            }
            LoginField.Password -> {
                if (step == LoginStep.Credentials) focusRequesters.password else null
            }
        }
        if (requester != null) {
            withFrameNanos { }
            requester.requestFocus()
            pendingFocus = null
        }
    }

    BackHandler(enabled = step == LoginStep.Credentials && !state.isSubmitting) {
        focusManager.clearFocus()
        clearCredentialError()
        serverEntryRequested = true
        pendingFocus = null
    }

    val handleServerChange: (String) -> Unit = { next ->
        serverEntryRequested = true
        onServerAddressChange(next)
    }
    val advanceFromServer = {
        if (onContinueFromServer()) {
            serverEntryRequested = false
            pendingFocus = LoginField.Username
        }
    }
    val changeServer = {
        clearCredentialError()
        serverEntryRequested = true
        pendingFocus = LoginField.Server
    }
    val submit = {
        if (state.canSubmit) {
            focusManager.clearFocus()
            onConnect()
        }
    }

    val imeVisible = WindowInsets.isImeVisible
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to MarinerPalette.Background,
                            0.18f to MarinerPalette.MaritimeOuter,
                            0.52f to MarinerPalette.Background,
                            1f to MarinerPalette.Background
                        )
                    )
                )
                .clipToBounds()
        ) {
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            val density = LocalDensity.current
            val layout = LoginLayout.resolve(
                width = viewportWidth,
                height = viewportHeight,
                fontScale = density.fontScale,
                densityRole = LocalMarinerThemeSnapshot.current.layout.density,
                imeVisible = imeVisible
            )
            val scrollState = rememberScrollState()
            val marginPx = with(density) { MarinerSpacing.sm.toPx() }
            val bringIntoViewSpec = remember(density) {
                LoginViewportBringIntoViewSpec(margin = marginPx)
            }
            val viewportRequest = rememberUpdatedState(
                LoginViewportRequest(
                    focusedField = focusedField,
                    width = viewportWidth,
                    height = viewportHeight,
                    layout = layout,
                    step = step,
                    notice = notice,
                    maintenanceNotice = maintenanceNotice,
                    errorMessage = state.errorMessage,
                    failureTarget = state.failureTarget,
                    cleartextWarning = LoginFlow.cleartextWarningAddress(state) != null,
                    usernameLength = state.username.length,
                    passwordLength = state.password.length,
                    isSubmitting = state.isSubmitting
                )
            )
            LaunchedEffect(focusedField, step) {
                if (focusedField == null) return@LaunchedEffect
                snapshotFlow { viewportRequest.value }
                    .distinctUntilChanged()
                    .collect {
                        withFrameNanos { }
                        val target = viewportRequest.value.focusedField ?: return@collect
                        fieldRequesters.requesterFor(target).bringIntoView()
                    }
            }
            LaunchedEffect(scrollState) {
                snapshotFlow { scrollState.maxValue }.collect { maxValue ->
                    if (scrollState.value > maxValue) {
                        scrollState.scrollTo(maxValue)
                    }
                }
            }
            val formModifier = if (layout.isHorizontal) {
                Modifier.width(layout.contentColumnWidth)
            } else {
                Modifier
                    .width(layout.contentColumnWidth)
                    .padding(top = if (imeVisible) MarinerSpacing.xs else MarinerSpacing.md)
            }
            val form: @Composable () -> Unit = {
                LoginForm(
                    layout = layout,
                    state = state,
                    step = step,
                    notice = notice,
                    maintenanceNotice = maintenanceNotice,
                    focusRequesters = focusRequesters,
                    fieldRequesters = fieldRequesters,
                    onFieldFocusChanged = handleFieldFocusChanged,
                    onServerAddressChange = handleServerChange,
                    onUsernameChange = onUsernameChange,
                    onPasswordChange = onPasswordChange,
                    onAdvanceFromServer = advanceFromServer,
                    onChangeServer = changeServer,
                    onSubmit = submit,
                    onSubmitFromPassword = submit,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    onRetryMaintenanceNotice = onRetryMaintenanceNotice,
                    showHeading = !imeVisible,
                    verticalSpacing = if (imeVisible) MarinerSpacing.sm else MarinerSpacing.md,
                    modifier = formModifier
                )
            }
            val showBrand = !imeVisible && step == LoginStep.Server
            val brand: (@Composable () -> Unit)? = if (showBrand) {
                {
                    LoginBrand(
                        layout = layout,
                        modifier = if (layout.isHorizontal) {
                            Modifier.width(layout.brandColumnWidth)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                    )
                }
            } else {
                null
            }
            CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .verticalScroll(scrollState)
                ) {
                    LoginComposition(
                        metrics = layout,
                        viewportHeight = viewportHeight,
                        centerVertically = !imeVisible,
                        brand = brand,
                        form = form
                    )
                }
            }
        }
    }
}
