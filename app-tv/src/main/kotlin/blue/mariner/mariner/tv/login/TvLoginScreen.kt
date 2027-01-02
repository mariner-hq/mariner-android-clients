package blue.mariner.mariner.tv.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.tv.localServerAccess
import kotlinx.coroutines.flow.collect

@Composable
fun TvLoginRoute(
    sessionNotice: String? = null,
    onClearSessionNotice: () -> Unit = {},
    viewModel: TvLoginViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val access = localServerAccess(state.serverAddress)
    LifecycleStartEffect(viewModel) {
        viewModel.onLoginStarted()
        onStopOrDispose { viewModel.onLoginStopped() }
    }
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
        onConnect = { access.connect(viewModel::submit) },
        onStartDeviceSignIn = {
            onClearSessionNotice()
            access.connect(viewModel::startDeviceSignIn)
        },
        onCancelDeviceSignIn = viewModel::cancelDeviceSignIn,
        onContinueFromServer = viewModel::continueFromServer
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
    sessionNotice: String? = null,
    onContinueFromServer: () -> Boolean = {
        TvLoginFlow.canContinueFromServer(state) &&
            TvLoginFlow.isValidServerAddress(state.serverAddress)
    },
    onBack: () -> Unit = {},
    onStartDeviceSignIn: (() -> Unit)? = null,
    onCancelDeviceSignIn: () -> Unit = {}
) {
    val notice = state.noticeMessage ?: sessionNotice
    val focusManager = LocalFocusManager.current
    var step by rememberSaveable { mutableStateOf(TvLoginFlow.initialStep(state)) }
    var serverEdited by rememberSaveable { mutableStateOf(false) }
    if (state.deviceSignIn != null) {
        TvDeviceSignInScreen(
            state = state.deviceSignIn,
            serverAddress = state.serverAddress,
            onCancel = onCancelDeviceSignIn,
            modifier = modifier
        )
        return
    }
    val imeVisible = WindowInsets.isImeVisible
    val focus = rememberTvLoginFocus(step, imeVisible)
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val fieldGeometry = remember(scrollState) {
        TvLoginFieldGeometry { scrollState.value }
    }

    fun showField(target: TvLoginField) {
        step = target.step
        serverEdited = step == TvLoginStep.Server
        focus.pending = target
    }

    LaunchedEffect(state.serverAddress) {
        val next = TvLoginFlow.stepAfterAddressRestored(
            current = step,
            serverWasEdited = serverEdited,
            serverAddress = state.serverAddress
        )
        if (next != step) showField(next.initialFocus)
    }

    LaunchedEffect(state.errorMessage, state.errorTarget) {
        if (state.isSubmitting) return@LaunchedEffect
        TvLoginFlow.errorFocusTarget(state)?.let(::showField)
    }

    val handleServerChange: (String) -> Unit = { next ->
        serverEdited = true
        val clearPassword = state.password.isNotEmpty() &&
            TvLoginFlow.shouldClearPasswordOnServerChange(state.serverAddress, next)
        onServerAddressChange(next)
        if (clearPassword) {
            onPasswordChange("")
        }
    }
    val advanceFromServer = {
        if (onContinueFromServer()) {
            focus.advance(TvLoginField.Server, TvLoginField.Username)
            showField(TvLoginField.Username)
        }
    }
    val changeServer = {
        focus.dismiss()
        onPasswordChange("")
        showField(TvLoginField.Server)
    }
    // Done and hardware Enter can arrive before the next view model emission is rendered.
    var hasPassword by remember(state.password) { mutableStateOf(state.password.isNotEmpty()) }
    val submit = {
        if (state.canSubmitWithPassword(hasPassword)) {
            focus.dismiss()
            focusManager.clearFocus()
            onConnect()
        }
    }
    BackHandler(enabled = step == TvLoginStep.Credentials || imeVisible) {
        when (TvLoginFlow.backAction(step, imeVisible)) {
            TvLoginBackAction.DismissIme -> focus.dismiss()
            TvLoginBackAction.ToServer -> changeServer()
            TvLoginBackAction.Exit -> onBack()
        }
    }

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
                .clipToBounds()
        ) {
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            val layout = TvLoginLayout.resolve(
                width = viewportWidth,
                height = viewportHeight,
                fontScale = density.fontScale,
                densityRole = LocalMarinerThemeSnapshot.current.layout.density,
                imeVisible = imeVisible
            )
            LaunchedEffect(
                scrollState,
                fieldGeometry.version,
                focus.focused,
                imeVisible,
                viewportHeight,
                state.errorMessage,
                state.errorTarget,
                notice,
                step,
                layout.isLargeText
            ) {
                val marginPx = with(density) { layout.verticalMargin.roundToPx() }
                snapshotFlow { scrollState.maxValue }.collect { maxValue ->
                    if (scrollState.value > maxValue) {
                        scrollState.scrollTo(maxValue)
                    }
                    val field = focus.focused ?: return@collect
                    val bounds = fieldGeometry.bounds(field) ?: return@collect
                    val viewportPx = scrollState.viewportSize.takeIf { it > 0 }
                        ?: with(density) { viewportHeight.roundToPx() }
                    val target = TvLoginScrollTarget.resolve(
                        bounds = bounds,
                        viewportPx = viewportPx,
                        marginPx = marginPx,
                        maxValue = maxValue
                    )
                    if (scrollState.value != target) {
                        scrollState.scrollTo(target)
                    }
                }
            }
            val form: @Composable () -> Unit = {
                TvLoginForm(
                    layout = layout,
                    state = state,
                    step = step,
                    notice = notice,
                    focus = focus,
                    onServerAddressChange = handleServerChange,
                    onUsernameChange = onUsernameChange,
                    onPasswordChange = {
                        hasPassword = it.isNotEmpty()
                        onPasswordChange(it)
                    },
                    onAdvanceFromServer = advanceFromServer,
                    onChangeServer = changeServer,
                    onSubmit = submit,
                    onStartDeviceSignIn = onStartDeviceSignIn,
                    availableHeight = (viewportHeight - layout.verticalMargin * 2)
                        .coerceAtLeast(0.dp),
                    fieldGeometry = fieldGeometry,
                    modifier = Modifier.width(layout.formColumnWidth)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onGloballyPositioned { coordinates ->
                        fieldGeometry.onViewportPositioned(coordinates.positionInRoot().y)
                    }
                    .verticalScroll(scrollState)
            ) {
                TvLoginComposition(
                    layout = layout,
                    viewportHeight = viewportHeight,
                    form = form
                )
            }
        }
    }
}
