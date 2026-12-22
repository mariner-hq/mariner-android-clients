package blue.mariner.mariner.party

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.playback.PlaybackSurface

@Composable
fun PartyLiveRoute(
    partyId: String,
    onBack: () -> Unit,
    viewModel: PartyLiveViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var showLeaveConfirm by rememberSaveable(partyId) { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    LaunchedEffect(partyId) { viewModel.load(partyId) }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onBackground()
        }
    }
    LaunchedEffect(state.isClosed) {
        if (state.isClosed) onBack()
    }
    val requestClose: () -> Unit = {
        when (state.phase) {
            PartyLivePhase.PlaybackEnded,
            is PartyLivePhase.Ended,
            is PartyLivePhase.Failed -> viewModel.closeAfterEnd()
            else -> showLeaveConfirm = true
        }
    }
    BackHandler { requestClose() }
    PartyLiveScreen(
        state = state,
        reducedMotion = reducedMotion,
        onRequestLeave = requestClose,
        onCloseAfterEnd = viewModel::closeAfterEnd,
        onRetry = viewModel::retry,
        onTogglePlayPause = viewModel::togglePlayback,
        onSeek = viewModel::seekTo,
        onSkip = viewModel::skip,
        onChatDraftChange = viewModel::onChatDraftChanged,
        onSendChat = viewModel::sendChat,
        onReaction = viewModel::sendReaction,
        onChatOpenChange = viewModel::onChatOpenChanged,
        onDismissToast = viewModel::dismissToast,
        onRetrySubtitles = viewModel::retrySharedSubtitles,
        onSelectSubtitle = viewModel::selectSharedSubtitle,
        onClearSubtitle = viewModel::clearSharedSubtitle,
        playerSurface = { modifier ->
            PlaybackSurface(engine = viewModel.playbackEngine, modifier = modifier)
        }
    )
    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.party_leaveConfirmTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.party_leaveConfirmBody),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            },
            confirmButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.party_leave),
                    onClick = {
                        showLeaveConfirm = false
                        viewModel.leaveAndClose()
                    },
                    destructive = true
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.party_cancel),
                    onClick = { showLeaveConfirm = false }
                )
            },
            containerColor = MarinerPalette.SurfaceContainer
        )
    }
}

@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reducedMotion by remember(context) { mutableStateOf(readReducedMotion(context)) }
    DisposableEffect(context, lifecycleOwner) {
        val update = { reducedMotion = readReducedMotion(context) }
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                update()
            }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(uri, false, contentObserver)
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                update()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        update()
        onDispose {
            context.contentResolver.unregisterContentObserver(contentObserver)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }
    return reducedMotion
}

internal fun readReducedMotion(context: Context): Boolean = Settings.Global.getFloat(
    context.contentResolver,
    Settings.Global.ANIMATOR_DURATION_SCALE,
    1f
) == 0f

@Composable
fun PartyLiveScreen(
    state: PartyLiveUiState,
    onRequestLeave: () -> Unit,
    onCloseAfterEnd: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Double) -> Unit,
    onSkip: (Double) -> Unit,
    onChatDraftChange: (String) -> Unit,
    onSendChat: () -> Unit,
    onReaction: (String) -> Unit,
    onChatOpenChange: (Boolean) -> Unit,
    onDismissToast: (Long) -> Unit,
    onRetrySubtitles: () -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onClearSubtitle: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    reducedMotion: Boolean = false,
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
) {
    var showChat by rememberSaveable(state.partyId) { mutableStateOf(false) }
    var showSettings by rememberSaveable(state.partyId) { mutableStateOf(false) }
    val terminal = state.phase.isTerminal
    LaunchedEffect(showChat) { onChatOpenChange(showChat) }
    LaunchedEffect(terminal) {
        if (terminal) {
            showChat = false
            showSettings = false
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.SurfaceContainerLowest)
            .safeDrawingPadding()
    ) {
        playerSurface(Modifier.matchParentSize())
        when (val phase = state.phase) {
            PartyLivePhase.Loading -> PartyLiveLoadingOverlay()
            PartyLivePhase.PlaybackEnded -> PartyLiveEndedOverlay(
                title = stringResource(R.string.playback_ended),
                message = stringResource(R.string.playback_endedMessage),
                onClose = onCloseAfterEnd
            )
            is PartyLivePhase.Ended -> PartyLiveEndedOverlay(
                title = stringResource(R.string.party_partyEnded),
                message = if (phase.reason == PartyEndReason.StreamFailed) {
                    stringResource(R.string.party_streamFailed)
                } else {
                    stringResource(R.string.party_endedNote)
                },
                onClose = onCloseAfterEnd
            )
            is PartyLivePhase.Failed -> PartyLiveEndedOverlay(
                title = stringResource(R.string.party_couldNotPlay),
                message = phase.message,
                onClose = onCloseAfterEnd,
                onRetry = onRetry.takeIf { phase.canRetry }
            )
            PartyLivePhase.Ready -> {
                PartyLiveControlsOverlay(
                    state = state,
                    reducedMotion = reducedMotion,
                    onRequestLeave = onRequestLeave,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeek = onSeek,
                    onSkip = onSkip,
                    onOpenChat = { showChat = true },
                    onOpenSettings = { showSettings = true },
                    onDismissToast = { id ->
                        onDismissToast(id)
                        showChat = true
                    }
                )
            }
        }
    }
    if (!terminal && showChat) {
        PartyChatSheet(
            chat = state.chat,
            viewerId = state.viewerId,
            enabled = !terminal,
            onDraftChange = onChatDraftChange,
            onSend = onSendChat,
            onReaction = onReaction,
            onClose = { showChat = false }
        )
    }
    if (!terminal && showSettings) {
        PartySettingsSheet(
            state = state,
            enabled = !terminal,
            onClose = { showSettings = false },
            onRetrySubtitles = onRetrySubtitles,
            onSelectTrack = onSelectSubtitle,
            onClear = onClearSubtitle
        )
    }
}

@Composable
private fun PartyLiveLoadingOverlay() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(MarinerRadius.large),
            color = MarinerPalette.SurfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(MarinerSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerLoading(
                    contentDescription = stringResource(R.string.playback_loadingAccessibility)
                )
                Text(
                    text = stringResource(R.string.playback_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.TextMuted
                )
            }
        }
    }
}

@Composable
private fun PartyLiveEndedOverlay(
    title: String,
    message: String,
    onClose: () -> Unit,
    onRetry: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(MarinerSpacing.lg),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            shape = RoundedCornerShape(MarinerRadius.large),
            color = MarinerPalette.SurfaceContainer,
            border = BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.OutlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(MarinerSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                if (onRetry != null) {
                    MarinerPrimaryButton(
                        text = stringResource(R.string.playback_retry),
                        onClick = onRetry
                    )
                }
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_close),
                    onClick = onClose
                )
            }
        }
    }
}
