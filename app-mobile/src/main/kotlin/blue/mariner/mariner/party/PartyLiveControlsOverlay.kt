package blue.mariner.mariner.party

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun BoxScope.PartyLiveControlsOverlay(
    state: PartyLiveUiState,
    reducedMotion: Boolean,
    onRequestLeave: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Double) -> Unit,
    onSkip: (Double) -> Unit,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissToast: (Long) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Reserve room for three actions, the viewer cluster and a scaled title.
        val actionsWidth = MarinerSpacing.minTouchTarget * 7
        val titleWidth = MarinerSpacing.minTouchTarget * 3 * LocalDensity.current.fontScale
        val compact = maxWidth < actionsWidth + titleWidth
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
        ) {
            PartyLiveTopBar(
                compact = compact,
                state = state,
                onRequestLeave = onRequestLeave,
                onOpenChat = onOpenChat,
                onOpenSettings = onOpenSettings
            )
            if (state.isBuffering) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MarinerPalette.SurfaceContainer
                    ) {
                        Box(modifier = Modifier.padding(MarinerSpacing.lg)) {
                            MarinerLoading(
                                contentDescription = stringResource(
                                    R.string.playback_bufferingAccessibility
                                )
                            )
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxWidth().weight(1f))
            }
            if (!state.isBuffering && !state.isPlaying) {
                PartyPausedCard(
                    state = state,
                    onTogglePlayPause = onTogglePlayPause
                )
            }
            PartyReactionFlyOver(
                reactions = state.chat.visibleReactions,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(horizontal = MarinerSpacing.lg)
            )
            if (state.chat.toasts.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MarinerSpacing.lg),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    state.chat.toasts.forEach { toast ->
                        val preview = stringResource(
                            R.string.party_chatPreviewFormat,
                            toast.displayName,
                            toast.body
                        )
                        Surface(
                            modifier = Modifier
                                .heightIn(min = MarinerSpacing.minTouchTarget)
                                .clip(RoundedCornerShape(MarinerRadius.large))
                                .clickable(role = Role.Button) { onDismissToast(toast.id) }
                                .semantics { contentDescription = preview },
                            shape = RoundedCornerShape(MarinerRadius.large),
                            color = MarinerPalette.SurfaceContainer
                        ) {
                            Text(
                                text = preview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MarinerPalette.TextFoam,
                                modifier = Modifier.padding(
                                    horizontal = MarinerSpacing.md,
                                    vertical = MarinerSpacing.sm
                                )
                            )
                        }
                    }
                }
            }
            state.actionError?.let { message ->
                PartyNoticeRow(
                    text = message,
                    error = true,
                    modifier = Modifier
                        .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            PartyLiveBottomControls(
                state = state,
                onTogglePlayPause = onTogglePlayPause,
                onSeek = onSeek,
                onSkip = onSkip
            )
        }
    }
}

@Composable
private fun PartyLiveTopBar(
    compact: Boolean,
    state: PartyLiveUiState,
    onRequestLeave: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.sm, vertical = MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        val leaveLabel = stringResource(R.string.party_leaveParty)
        Box(
            modifier = Modifier
                .size(MarinerSpacing.minTouchTarget)
                .clip(CircleShape)
                .background(MarinerPalette.SurfaceContainer)
                .clickable(role = Role.Button, onClick = onRequestLeave)
                .semantics { contentDescription = leaveLabel },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(MarinerSpacing.lg).clearAndSetSemantics {}) {
                val stroke = MarinerSpacing.xs.toPx() / 2
                drawLine(
                    color = MarinerPalette.OnMedia,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = MarinerPalette.OnMedia,
                    start = Offset(size.width, 0f),
                    end = Offset(0f, size.height),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
        if (!compact) PartyLiveTitle(state, Modifier.weight(1f))
        Box(modifier = if (compact) Modifier.weight(1f) else Modifier) {
            PartyParticipantCluster(state)
        }
        val chatLabel = if (state.chat.unreadCount > 0) {
            stringResource(R.string.party_chatOpenUnreadFormat, state.chat.unreadCount)
        } else {
            stringResource(R.string.party_chatOpen)
        }
        Box(
            modifier = Modifier
                .size(MarinerSpacing.minTouchTarget)
                .clip(CircleShape)
                .background(MarinerPalette.SurfaceContainer)
                .clickable(role = Role.Button, onClick = onOpenChat)
                .semantics { contentDescription = chatLabel },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "\uD83D\uDCAC",
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnMedia,
                modifier = Modifier.clearAndSetSemantics {}
            )
            if (state.chat.unreadCount > 0) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(MarinerSpacing.minTouchTarget * 0.45f)
                        .clearAndSetSemantics {},
                    shape = CircleShape,
                    color = MarinerPalette.PortLightActionContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = state.chat.unreadCount.coerceAtMost(99).toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MarinerPalette.PortLightActionContent
                        )
                    }
                }
            }
        }
        val settingsLabel = stringResource(R.string.playback_settingsTitle)
        Box(
            modifier = Modifier
                .size(MarinerSpacing.minTouchTarget)
                .clip(CircleShape)
                .background(MarinerPalette.SurfaceContainer)
                .clickable(role = Role.Button, onClick = onOpenSettings)
                .semantics { contentDescription = settingsLabel },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "\u2699",
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnMedia,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
    if (compact) {
        PartyLiveTitle(state, Modifier.padding(horizontal = MarinerSpacing.lg))
    }
}

@Composable
private fun PartyLiveTitle(state: PartyLiveUiState, modifier: Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs / 2)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = stringResource(R.string.party_live),
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.PortLightForeground
            )
            if (state.isSynced) {
                val syncedLabel = stringResource(R.string.party_synced)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MarinerRadius.small))
                        .background(MarinerPalette.SurfaceContainer)
                        .padding(
                            horizontal = MarinerSpacing.xs,
                            vertical = MarinerSpacing.xs / 2
                        )
                        .semantics { contentDescription = syncedLabel },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Box(
                        modifier = Modifier
                            .size(MarinerSpacing.xs)
                            .clip(CircleShape)
                            .background(MarinerPalette.PortLightForeground)
                            .clearAndSetSemantics {}
                    )
                    Text(
                        text = syncedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MarinerPalette.OnMedia
                    )
                }
            }
        }
        Text(
            text = state.title.trim().ifEmpty {
                stringResource(R.string.detail_untitled)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnMedia,
            maxLines = 2
        )
    }
}

@Composable
private fun PartyParticipantCluster(state: PartyLiveUiState) {
    if (!(state.detail?.isLive ?: false)) return
    val watching = stringResource(R.string.party_watchingFormat, state.watchingCount)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(MarinerRadius.large))
            .background(MarinerPalette.SurfaceContainer)
            .padding(horizontal = MarinerSpacing.xs, vertical = MarinerSpacing.xs)
            .clearAndSetSemantics { contentDescription = watching },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        state.connectedSeats.take(4).forEach { seat ->
            PartyAvatar(name = seat.displayName, compact = true, avatarKey = seat.avatarKey)
        }
        Text(
            text = state.watchingCount.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MarinerPalette.OnMedia
        )
    }
}

@Composable
private fun PartyPausedCard(state: PartyLiveUiState, onTogglePlayPause: () -> Unit) {
    val pausedBy = state.pausedBy
    val title = when {
        pausedBy == null -> stringResource(R.string.party_pausedTitle)
        pausedBy.userId == state.viewerId -> stringResource(R.string.party_youPaused)
        else -> stringResource(R.string.party_pausedByFormat, pausedBy.displayName)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(MarinerRadius.large),
            color = MarinerPalette.SurfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(MarinerSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                if (pausedBy != null) {
                    PartyAvatar(name = pausedBy.displayName, avatarKey = pausedBy.avatarKey)
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                MarinerPrimaryButton(
                    text = stringResource(R.string.party_resumeTogether),
                    onClick = onTogglePlayPause,
                    enabled = !state.controlPending,
                    loading = state.controlPending
                )
            }
        }
    }
}
