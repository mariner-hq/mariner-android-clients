package blue.mariner.mariner.party

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import java.util.Locale

@Composable
internal fun PartySettingsSheet(
    state: PartyLiveUiState,
    onClose: () -> Unit,
    onRetrySubtitles: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onClear: () -> Unit,
    enabled: Boolean = true
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MarinerPalette.Background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                MarinerTopBar(
                    title = stringResource(R.string.playback_settingsTitle),
                    actionText = stringResource(R.string.playback_close),
                    onAction = onClose
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
                ) {
                    InfoSection(
                        title = stringResource(R.string.party_quality),
                        note = stringResource(R.string.party_qualityNote)
                    )
                    if (state.sharedTierNames.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.party_sharedTiersFormat,
                                state.sharedTierNames.joinToString(
                                    stringResource(R.string.common_listSeparator)
                                )
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.TextMuted
                        )
                    }
                    InfoSection(
                        title = stringResource(R.string.party_playbackSpeed),
                        note = stringResource(R.string.party_speedNote)
                    )
                    SharedSubtitlesSection(
                        subtitles = state.subtitles,
                        enabled = enabled,
                        onRetry = onRetrySubtitles,
                        onSelectTrack = onSelectTrack,
                        onClear = onClear
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoSection(title: String, note: String) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.TextFoam,
            modifier = Modifier.semantics { heading() }
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(MarinerRadius.medium),
            color = MarinerPalette.SurfaceContainer
        ) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextMuted,
                modifier = Modifier.padding(MarinerSpacing.md)
            )
        }
    }
}

@Composable
private fun SharedSubtitlesSection(
    subtitles: PartySharedSubtitleUiState,
    enabled: Boolean,
    onRetry: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onClear: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Text(
            text = stringResource(R.string.playback_subtitlesSection),
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.TextFoam,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = stringResource(R.string.party_sharedSubtitlesNote),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.TextMuted
        )
        when (subtitles.phase) {
            PartySubtitleDiscoveryPhase.Idle, PartySubtitleDiscoveryPhase.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    MarinerLoading(
                        contentDescription = stringResource(
                            R.string.playback_subtitlesLoadingAccessibility
                        )
                    )
                    Text(
                        text = stringResource(R.string.playback_subtitlesLoading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
            }
            PartySubtitleDiscoveryPhase.Failed -> {
                Text(
                    text = stringResource(R.string.playback_subtitlesFailed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_tryAgain),
                    onClick = onRetry,
                    enabled = enabled
                )
            }
            PartySubtitleDiscoveryPhase.Loaded -> {
                if (subtitles.burnableTracks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.party_sharedSubtitlesNone),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                } else {
                    val offLabel = stringResource(R.string.playback_subtitlesOff)
                    val offSelected = subtitles.effectiveTrackId == null
                    SubtitleChoiceRow(
                        title = offLabel,
                        detail = null,
                        badges = emptyList(),
                        selected = offSelected,
                        enabled = enabled && !subtitles.isUpdating && !offSelected,
                        onClick = onClear
                    )
                    subtitles.burnableTracks.forEach { track ->
                        val selected = subtitles.effectiveTrackId == track.id
                        SubtitleChoiceRow(
                            title = track.label,
                            detail = trackDetail(track),
                            badges = trackBadges(track),
                            selected = selected,
                            enabled = enabled && !subtitles.isUpdating && !selected,
                            onClick = { onSelectTrack(track.id) }
                        )
                    }
                }
                if (subtitles.isUpdating) {
                    Row(
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                    ) {
                        MarinerLoading(
                            contentDescription = stringResource(
                                R.string.party_sharedSubtitlesUpdating
                            )
                        )
                        Text(
                            text = stringResource(R.string.party_sharedSubtitlesUpdating),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.TextMuted
                        )
                    }
                }
                if (subtitles.requestFailed) {
                    Text(
                        text = stringResource(R.string.party_sharedSubtitlesFailed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                if (subtitles.sharedTrackId != null) {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.party_sharedSubtitlesClear),
                        onClick = onClear,
                        enabled = enabled && !subtitles.isUpdating,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleChoiceRow(
    title: String,
    detail: String?,
    badges: List<String>,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val selectedLabel = stringResource(R.string.playback_subtitlesSelected)
    val selectedContainer = MarinerPalette.PortLightActionContainer
    val selectedContent = MarinerPalette.PortLightActionContent
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = if (selected) selectedContainer else MarinerPalette.SurfaceContainer,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = if (selected) selectedContainer else MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) selectedContent else MarinerPalette.TextFoam
                )
                detail?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) selectedContent else MarinerPalette.TextMuted
                    )
                }
                if (badges.isNotEmpty()) {
                    Text(
                        text = badges.joinToString(
                            stringResource(R.string.common_listSeparator)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) selectedContent else MarinerPalette.TextMuted
                    )
                }
            }
            if (selected) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = selectedContent
                )
            }
        }
    }
}

private fun trackDetail(track: PlaybackSubtitleTrack): String? {
    if (track.title?.trim().isNullOrEmpty()) return null
    val language = track.language?.trim().orEmpty()
    if (language.isEmpty()) return null
    return language.uppercase(Locale.ROOT)
}

@Composable
private fun trackBadges(track: PlaybackSubtitleTrack): List<String> = buildList {
    if (track.forced) add(stringResource(R.string.playback_trackFlagForced))
    if (track.hearingImpaired) add(stringResource(R.string.playback_trackFlagHearingImpaired))
}
