package blue.mariner.mariner.party

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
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
                                style = MaterialTheme.typography.bodyMedium,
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
    Column(
        modifier = Modifier.fillMaxWidth().background(MarinerPalette.SurfaceContainerLow)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.sm, vertical = MarinerSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            MarinerIconButton(
                icon = MarinerIcon.Close,
                contentDescription = stringResource(R.string.party_leaveParty),
                onClick = onRequestLeave
            )
            if (!compact) {
                PartyLiveTitle(state, Modifier.weight(1f))
                PartyParticipantCluster(state)
            }
            val chatLabel = if (state.chat.unreadCount > 0) {
                stringResource(R.string.party_chatOpenUnreadFormat, state.chat.unreadCount)
            } else {
                stringResource(R.string.party_chatOpen)
            }
            FlowRow(
                modifier = (if (compact) Modifier.weight(1f) else Modifier)
                    .wrapContentWidth(Alignment.End)
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .widthIn(min = MarinerSpacing.minTouchTarget)
                    .clip(RoundedCornerShape(MarinerRadius.medium))
                    .clickable(role = Role.Button, onClick = onOpenChat)
                    .semantics { contentDescription = chatLabel }
                    .padding(horizontal = MarinerSpacing.sm),
                itemVerticalAlignment = Alignment.CenterVertically,
                verticalArrangement = Arrangement.Center,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs, Alignment.End)
            ) {
                Text(
                    text = stringResource(R.string.party_chatTitle),
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.clearAndSetSemantics {}
                )
                if (state.chat.unreadCount > 0) {
                    Surface(
                        modifier = Modifier.clearAndSetSemantics {},
                        shape = CircleShape,
                        color = MarinerPalette.PortLightActionContainer
                    ) {
                        Box(
                            modifier = Modifier.padding(
                                horizontal = MarinerSpacing.sm,
                                vertical = MarinerSpacing.xs
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.chat.unreadCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MarinerPalette.PortLightActionContent
                            )
                        }
                    }
                }
            }
            MarinerIconButton(
                icon = MarinerIcon.Settings,
                contentDescription = stringResource(R.string.playback_settingsTitle),
                onClick = onOpenSettings
            )
        }
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MarinerSpacing.lg)
                    .padding(bottom = MarinerSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PartyLiveTitle(state, Modifier.weight(1f))
                PartyParticipantCluster(state)
            }
        }
    }
}

@Composable
private fun PartyLiveTitle(state: PartyLiveUiState, modifier: Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs / 2)
    ) {
        FlowRow(
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.party_live),
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.PortLightForeground
            )
            if (state.isSynced) {
                val syncedLabel = stringResource(R.string.party_synced)
                Row(
                    modifier = Modifier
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
                        style = MaterialTheme.typography.labelLarge,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
        Text(
            text = state.title.trim().ifEmpty {
                stringResource(R.string.detail_untitled)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
    }
}

@Composable
private fun PartyParticipantCluster(state: PartyLiveUiState) {
    if (!(state.detail?.isLive ?: false)) return
    val watching = stringResource(R.string.party_watchingFormat, state.watchingCount)
    FlowRow(
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = watching },
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        state.connectedSeats.take(4).forEach { seat ->
            PartyAvatar(name = seat.displayName, compact = true, avatarKey = seat.avatarKey)
        }
        Text(
            text = state.watchingCount.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.OnSurface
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
            modifier = Modifier.widthIn(max = MarinerSpacing.authFormMaxWidth).fillMaxWidth(),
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
