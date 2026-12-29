package blue.mariner.mariner.party

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyPresence
import blue.mariner.mariner.core.playback.party.PartySeat

@Composable
internal fun LobbyContent(
    state: PartyLobbyUiState,
    detail: PartyDetail,
    onJoin: () -> Unit,
    onToggleReady: () -> Unit,
    onStart: () -> Unit,
    onLeave: () -> Unit,
    onWatchLive: () -> Unit
) {
    val mySeat = detail.seatFor(state.viewerId)
    val isMember = mySeat != null
    val gate = PartyPresence.readyGate(detail.seats, state.viewerId)
    val watching = PartyPresence.watchingCount(detail.seats)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            PartyArtworkPlaceholder(
                modifier = Modifier.size(
                    width = MarinerSpacing.minTouchTarget * 1.75f,
                    height = MarinerSpacing.minTouchTarget * 2.5f
                ),
                posterUrl = detail.posterUrl
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Text(
                    text = detail.itemTitle.trim().ifEmpty {
                        stringResource(R.string.detail_untitled)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    PartyAvatar(
                        name = detail.createdBy.displayName.trim().ifEmpty {
                            stringResource(R.string.party_unknownCreator)
                        },
                        avatarKey = detail.createdBy.avatarKey
                    )
                    Text(
                        text = stringResource(
                            R.string.party_startedByFormat,
                            detail.createdBy.displayName.trim().ifEmpty {
                                stringResource(R.string.party_unknownCreator)
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    PartyBadge(live = detail.isLive)
                    if (isMember) {
                        Text(
                            text = stringResource(R.string.party_watchingFormat, watching),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.TextMuted
                        )
                    }
                }
            }
        }
        if (state.membershipLost && !isMember) {
            PartyNoticeRow(
                text = stringResource(R.string.party_notAMember),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
            detail.seats.forEach { seat ->
                PartySeatRow(
                    seat = seat,
                    isMe = seat.userId == state.viewerId,
                    viewerId = state.viewerId,
                    showReady = !detail.isLive
                )
            }
        }
        if (!state.showJoinLiveConfirm) {
            state.actionError?.let { message ->
                PartyNoticeRow(
                    text = message,
                    error = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
        if (isMember && !detail.isLive) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                val gateText = if (gate.everyoneReady) {
                    stringResource(R.string.party_everyoneReady)
                } else {
                    stringResource(
                        R.string.party_seatsReadyFormat,
                        gate.readyCount,
                        gate.presentCount
                    )
                }
                Text(
                    text = gateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                MarinerSecondaryButton(
                    text = stringResource(
                        if (mySeat.ready) R.string.party_ready else R.string.party_markReady
                    ),
                    onClick = onToggleReady,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                MarinerPrimaryButton(
                    text = stringResource(R.string.party_startWatching),
                    onClick = onStart,
                    enabled = !state.isBusy && gate.everyoneReady,
                    loading = state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                if (gate.presentCount < 2) {
                    Text(
                        text = stringResource(R.string.party_waitingForOthers),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                } else if (!gate.everyoneReady) {
                    Text(
                        text = stringResource(R.string.party_waitingForReady),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
                MarinerSecondaryButton(
                    text = stringResource(R.string.party_leave),
                    onClick = onLeave,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (isMember && detail.isLive) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerPrimaryButton(
                    text = stringResource(R.string.party_backToWatching),
                    onClick = onWatchLive,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.party_leave),
                    onClick = onLeave,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (!isMember) {
            MarinerPrimaryButton(
                text = stringResource(R.string.party_join),
                onClick = onJoin,
                enabled = !state.isBusy,
                loading = state.isBusy,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PartySeatRow(seat: PartySeat, isMe: Boolean, viewerId: String, showReady: Boolean) {
    val present = PartyPresence.isPresent(seat, viewerId)
    val you = stringResource(R.string.party_you)
    val name = if (isMe) "${seat.displayName} ($you)" else seat.displayName
    val presence = stringResource(if (present) R.string.party_online else R.string.party_away)
    val readyLabel =
        stringResource(if (seat.ready) R.string.party_ready else R.string.party_waiting)
    val separator = stringResource(R.string.common_listSeparator)
    val description = if (showReady) {
        listOf(name, presence, readyLabel).joinToString(separator)
    } else {
        listOf(name, presence).joinToString(separator)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = description },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PartyAvatar(name = seat.displayName, avatarKey = seat.avatarKey)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.TextFoam
                )
                Text(
                    text = presence,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (present) {
                        MarinerPalette.PortLightForeground
                    } else {
                        MarinerPalette.Warning
                    }
                )
            }
            if (showReady) {
                Text(
                    text = readyLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (seat.ready) {
                        MarinerPalette.PortLightForeground
                    } else {
                        MarinerPalette.TextMuted
                    }
                )
            }
        }
    }
}

@Composable
internal fun JoinLiveConfirmationDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy
        )
    ) {
        Surface(
            shape = RoundedCornerShape(MarinerRadius.large),
            color = MarinerPalette.SurfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                Text(
                    text = stringResource(R.string.party_joinLiveTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.party_joinLiveBody),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                errorMessage?.let { message ->
                    PartyNoticeRow(
                        text = message,
                        error = true,
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                }
                MarinerPrimaryButton(
                    text = stringResource(R.string.party_joinLive),
                    onClick = onConfirm,
                    enabled = !isBusy,
                    loading = isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.party_cancel),
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
