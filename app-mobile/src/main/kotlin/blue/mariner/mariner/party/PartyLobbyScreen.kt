package blue.mariner.mariner.party

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.party.PartyEndReason

@Composable
fun PartyLobbyRoute(
    partyId: String,
    onBack: () -> Unit,
    onWatchLive: (String) -> Unit,
    onOpenItem: (String) -> Unit = {},
    viewModel: PartyLobbyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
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
    LaunchedEffect(state.openLiveRequested) {
        if (state.openLiveRequested) {
            viewModel.consumeOpenLiveRequested()
            onWatchLive(partyId)
        }
    }
    LaunchedEffect(state.exitRequested) {
        if (state.exitRequested) {
            viewModel.consumeExitRequested()
            onBack()
        }
    }
    PartyLobbyScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onJoin = viewModel::requestJoin,
        onConfirmJoinLive = viewModel::confirmJoinLive,
        onDismissJoinLive = viewModel::dismissJoinLiveConfirm,
        onToggleReady = viewModel::toggleReady,
        onStart = viewModel::start,
        onLeave = viewModel::leave,
        onWatchLive = { onWatchLive(partyId) },
        onOpenItem = onOpenItem
    )
}

@Composable
fun PartyLobbyScreen(
    state: PartyLobbyUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onJoin: () -> Unit = {},
    onConfirmJoinLive: () -> Unit = {},
    onDismissJoinLive: () -> Unit = {},
    onToggleReady: () -> Unit = {},
    onStart: () -> Unit = {},
    onLeave: () -> Unit = {},
    onWatchLive: () -> Unit = {},
    onOpenItem: (String) -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MarinerTopBar(
            title = stringResource(R.string.party_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (state.presentation) {
            PartyLobbyPresentation.Loading -> LobbyLoading()
            PartyLobbyPresentation.Failed -> Column(
                modifier = Modifier
                    .widthIn(max = MarinerSpacing.maxContentWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MarinerSpacing.lg),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MarinerMessage(
                    title = stringResource(R.string.party_couldNotLoad),
                    message = state.errorMessage.orEmpty(),
                    actionText = stringResource(R.string.common_tryAgain),
                    onAction = onRetry
                )
            }
            PartyLobbyPresentation.Ended -> LobbyEnded(
                state = state,
                onOpenItem = onOpenItem
            )
            PartyLobbyPresentation.Lobby -> state.detail?.let { detail ->
                LobbyContent(
                    state = state,
                    detail = detail,
                    onJoin = onJoin,
                    onToggleReady = onToggleReady,
                    onStart = onStart,
                    onLeave = onLeave,
                    onWatchLive = onWatchLive
                )
            }
        }
    }
    if (state.showJoinLiveConfirm) {
        JoinLiveConfirmationDialog(
            isBusy = state.isBusy,
            errorMessage = state.actionError,
            onConfirm = onConfirmJoinLive,
            onDismiss = onDismissJoinLive
        )
    }
}

@Composable
private fun LobbyLoading() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.common_loading))
        Text(
            text = stringResource(R.string.common_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun LobbyEnded(state: PartyLobbyUiState, onOpenItem: (String) -> Unit) {
    val message = if (state.endedReason == PartyEndReason.StreamFailed) {
        stringResource(R.string.party_streamFailed)
    } else {
        stringResource(R.string.party_endedNote)
    }
    val itemId = state.detail?.itemId?.takeIf { it.isNotBlank() }
    Column(
        modifier = Modifier
            .widthIn(max = MarinerSpacing.maxContentWidth)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md, Alignment.CenterVertically)
    ) {
        MarinerMessage(
            title = stringResource(R.string.party_partyEnded),
            message = message
        )
        if (itemId != null) {
            MarinerSecondaryButton(
                text = stringResource(R.string.party_backToTitle),
                onClick = { onOpenItem(itemId) }
            )
        }
    }
}
