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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlinx.coroutines.flow.collect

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
        onConnect = viewModel::submit,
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
    onBack: () -> Unit = {}
) {
    val notice = state.noticeMessage ?: sessionNotice
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focus = remember { TvLoginFocusRequesters() }
    var step by rememberSaveable { mutableStateOf(TvLoginFlow.initialStep(state)) }
    var serverEdited by rememberSaveable { mutableStateOf(false) }
    var pendingFocus by remember { mutableStateOf<TvLoginField?>(TvLoginFlow.initialFocus(state)) }
    var focusedField by remember { mutableStateOf<TvLoginField?>(null) }
    var editingField by remember { mutableStateOf<TvLoginField?>(null) }
    var lastError by remember { mutableStateOf<Pair<String?, TvLoginField?>?>(null) }
    val imeVisible = WindowInsets.isImeVisible
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val fieldGeometry = remember(scrollState) {
        TvLoginFieldGeometry { scrollState.value }
    }

    // Remote D-pad focus never opens the TV keyboard on its own. Center on a
    // field deliberately enters editing; advancing while editing hands that
    // intent to the next field before focus moves, so transient focus loss
    // during a step change does not dismiss the keyboard. Leaving editing
    // clears the intent and dismisses the keyboard while keeping input intact.
    LaunchedEffect(imeVisible, editingField) {
        if (imeVisible && editingField == null) {
            keyboardController?.hide()
        }
    }

    LaunchedEffect(state.serverAddress) {
        val next = TvLoginFlow.stepAfterAddressRestored(
            current = step,
            serverWasEdited = serverEdited,
            serverAddress = state.serverAddress
        )
        if (next != step) {
            step = next
            if (next == TvLoginStep.Credentials) {
                pendingFocus = TvLoginField.Username
            }
        }
    }

    LaunchedEffect(state.errorMessage, state.errorTarget) {
        val error = state.errorMessage
        val errorKey = error to state.errorTarget
        if (error != null && !state.isSubmitting && errorKey != lastError) {
            val target = TvLoginFlow.errorFocusTarget(state)
            if (target != null) {
                when (target) {
                    TvLoginField.Server -> {
                        step = TvLoginStep.Server
                        serverEdited = true
                    }
                    TvLoginField.Username,
                    TvLoginField.Password -> {
                        if (step == TvLoginStep.Server) {
                            step = TvLoginStep.Credentials
                            serverEdited = false
                        }
                    }
                }
                pendingFocus = target
            }
        }
        lastError = errorKey
    }

    LaunchedEffect(step, pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        val requester = when (target) {
            TvLoginField.Server -> if (step == TvLoginStep.Server) focus.server else null
            TvLoginField.Username -> if (step == TvLoginStep.Credentials) focus.username else null
            TvLoginField.Password -> if (step == TvLoginStep.Credentials) focus.password else null
        }
        if (requester != null) {
            withFrameNanos { }
            requester.requestFocus()
            pendingFocus = null
        }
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
            editingField = if (editingField == TvLoginField.Server) {
                TvLoginField.Username
            } else {
                null
            }
            serverEdited = false
            step = TvLoginStep.Credentials
            pendingFocus = TvLoginField.Username
        }
    }
    val changeServer = {
        editingField = null
        keyboardController?.hide()
        onPasswordChange("")
        step = TvLoginStep.Server
        serverEdited = true
        pendingFocus = TvLoginField.Server
    }
    val submit = {
        if (state.canSubmit) {
            editingField = null
            focusManager.clearFocus()
            keyboardController?.hide()
            onConnect()
        }
    }
    val handleBack: () -> Unit = {
        when (TvLoginFlow.backAction(step, imeVisible)) {
            TvLoginBackAction.DismissIme -> {
                editingField = null
                keyboardController?.hide()
            }
            TvLoginBackAction.ToServer -> {
                editingField = null
                keyboardController?.hide()
                onPasswordChange("")
                step = TvLoginStep.Server
                serverEdited = true
                pendingFocus = TvLoginField.Server
            }
            TvLoginBackAction.Exit -> onBack()
        }
    }
    BackHandler(enabled = step == TvLoginStep.Credentials || imeVisible) {
        handleBack()
    }

    val handleFieldFocus = { field: TvLoginField, isFocused: Boolean ->
        if (isFocused) {
            focusedField = field
            if (editingField != field) {
                editingField = null
                keyboardController?.hide()
            }
        } else {
            // A newly composed field reports an initial unfocused state before
            // its pending focus request lands. Only a field that actually held
            // focus can end editing when it loses focus.
            val wasFocused = focusedField == field
            if (wasFocused) {
                focusedField = null
                if (editingField == field) {
                    editingField = null
                    keyboardController?.hide()
                }
            }
        }
    }
    val handleFieldEdit: (TvLoginField) -> Unit = { field ->
        editingField = field
        if (keyboardController != null) {
            keyboardController.show()
        }
    }
    val handleFieldAdvance: (TvLoginField) -> Unit = { target ->
        if (editingField != null) {
            editingField = target
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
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
                focusedField,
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
                    val field = focusedField ?: return@collect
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
                    onPasswordChange = onPasswordChange,
                    onAdvanceFromServer = advanceFromServer,
                    onChangeServer = changeServer,
                    onSubmit = submit,
                    onFieldFocus = handleFieldFocus,
                    onFieldEdit = handleFieldEdit,
                    onFieldAdvance = handleFieldAdvance,
                    showHeading = !imeVisible,
                    showPrivacyNote = !imeVisible,
                    verticalSpacing = if (imeVisible && state.errorMessage != null) {
                        MarinerSpacing.xs
                    } else if (imeVisible) {
                        MarinerSpacing.sm
                    } else if (layout.isLargeText) {
                        MarinerSpacing.sm
                    } else {
                        MarinerSpacing.md
                    },
                    availableHeight = (viewportHeight - layout.verticalMargin * 2)
                        .coerceAtLeast(0.dp),
                    fieldGeometry = fieldGeometry,
                    modifier = Modifier.width(layout.formColumnWidth)
                )
            }
            val brand: (@Composable () -> Unit)? = if (imeVisible) {
                null
            } else {
                {
                    TvLoginBrand(
                        layout = layout,
                        modifier = Modifier.width(layout.brandColumnWidth)
                    )
                }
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
                    centerVertically = !imeVisible,
                    brand = brand,
                    form = form
                )
            }
        }
    }
}
