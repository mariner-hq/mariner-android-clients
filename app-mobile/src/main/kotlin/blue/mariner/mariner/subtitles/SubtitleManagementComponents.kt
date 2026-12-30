package blue.mariner.mariner.subtitles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun joinLocalizedMetadata(parts: List<String>): String {
    val resources = LocalResources.current
    return parts.filter { it.isNotBlank() }.fold("") { acc, part ->
        if (acc.isEmpty()) {
            part
        } else {
            resources.getString(R.string.playback_trackMetadataSeparator, acc, part)
        }
    }
}

@Composable
internal fun TrackMetadataLine(track: SubtitleTrackUi, modifier: Modifier = Modifier) {
    val language = track.language?.trim()?.takeIf { it.isNotEmpty() }
        ?: stringResource(R.string.subtitles_languageUnknown)
    val format = buildList {
        add(stringResource(R.string.subtitles_languageValue, language))
        if (track.format.isNotBlank()) {
            add(stringResource(R.string.subtitles_formatValue, track.format))
        }
    }
    val availability = buildList {
        add(sourceLabel(track.source))
        add(availabilityLabel(track.availability))
        if (track.forced) add(stringResource(R.string.subtitles_flagForced))
        if (track.hearingImpaired) add(stringResource(R.string.subtitles_flagHearingImpaired))
        if (track.isDefault) add(stringResource(R.string.subtitles_flagDefault))
    }
    Column(modifier = modifier) {
        Text(
            text = joinLocalizedMetadata(availability),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurface
        )
        Text(
            text = joinLocalizedMetadata(format),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun sourceLabel(source: String): String = when (source.trim().lowercase()) {
    "downloaded" -> stringResource(R.string.subtitles_flagDownloaded)
    "embedded" -> stringResource(R.string.subtitles_flagEmbedded)
    "external" -> stringResource(R.string.subtitles_flagExternal)
    else -> source.trim()
}

@Composable
internal fun availabilityLabel(availability: SubtitleAvailabilityUi): String = when (availability) {
    SubtitleAvailabilityUi.Servable -> stringResource(R.string.subtitles_availabilityServable)
    SubtitleAvailabilityUi.BurnIn -> stringResource(R.string.subtitles_availabilityBurnIn)
    SubtitleAvailabilityUi.Unsupported -> stringResource(R.string.subtitles_availabilityUnsupported)
}

@Composable
internal fun ServerTrackRow(
    track: SubtitleTrackUi,
    onRequestDelete: ((SubtitleTrackUi) -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Text(
            text = track.label,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.semantics { heading() }
        )
        TrackMetadataLine(track)
        if (track.downloaded && onRequestDelete != null) {
            val deleteDescription = stringResource(
                R.string.subtitles_deleteDescription,
                track.label
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.subtitles_delete),
                onClick = { onRequestDelete(track) },
                destructive = true,
                modifier = Modifier.semantics { contentDescription = deleteDescription }
            )
        }
        if (onRequestDelete != null) {
            HorizontalDivider(
                modifier = Modifier.padding(top = MarinerSpacing.md),
                color = MarinerPalette.SurfaceContainerHigh
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CandidateCard(
    candidate: blue.mariner.mariner.playback.PlaybackSubtitleCandidate,
    isDownloading: Boolean,
    actionsEnabled: Boolean,
    onPreview: (blue.mariner.mariner.playback.PlaybackSubtitleCandidate) -> Unit,
    onDownload: (blue.mariner.mariner.playback.PlaybackSubtitleCandidate) -> Unit,
    modifier: Modifier = Modifier
) {
    val displayTitle = candidate.title?.trim()?.takeIf { it.isNotEmpty() }
        ?: stringResource(R.string.subtitles_candidateUntitled)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            val language = candidate.language?.trim()?.takeIf { it.isNotEmpty() }
                ?: stringResource(R.string.subtitles_languageUnknown)
            val format = candidate.format?.trim().orEmpty()
            val meta = if (format.isNotEmpty()) {
                stringResource(R.string.subtitles_candidateMetadata, language, format)
            } else {
                language
            }
            val details = buildList {
                add(meta)
                if (candidate.forced) add(stringResource(R.string.subtitles_flagForced))
                if (candidate.hearingImpaired) {
                    add(stringResource(R.string.subtitles_flagHearingImpaired))
                }
            }
            Text(
                text = joinLocalizedMetadata(details),
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurfaceVariant
            )
            Text(
                text = stringResource(R.string.subtitles_searchProvider, candidate.provider),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
            candidate.releaseName?.trim()?.takeIf { it.isNotEmpty() }?.let { release ->
                Text(
                    text = stringResource(R.string.subtitles_searchRelease, release),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            if (candidate.downloads != null || candidate.year != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)) {
                    candidate.downloads?.let { downloads ->
                        Text(
                            text = stringResource(
                                R.string.subtitles_searchDownloads,
                                downloads.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                    candidate.year?.let { year ->
                        Text(
                            text = stringResource(
                                R.string.subtitles_searchYear,
                                year.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                val previewDescription = stringResource(
                    R.string.subtitles_previewDescription,
                    displayTitle
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.subtitles_preview),
                    onClick = { onPreview(candidate) },
                    enabled = actionsEnabled,
                    modifier = Modifier.semantics { contentDescription = previewDescription }
                )
                val downloadDescription = stringResource(
                    R.string.subtitles_downloadDescription,
                    displayTitle
                )
                val downloadLabel = if (isDownloading) {
                    stringResource(R.string.subtitles_downloading)
                } else {
                    stringResource(R.string.subtitles_download)
                }
                MarinerPrimaryButton(
                    text = downloadLabel,
                    onClick = { onDownload(candidate) },
                    enabled = actionsEnabled && !isDownloading,
                    loading = isDownloading,
                    modifier = Modifier.semantics { contentDescription = downloadDescription }
                )
            }
        }
    }
}

@Composable
internal fun SubtitlePreviewPanel(
    state: SubtitlePreviewState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is SubtitlePreviewState.Closed) return
    val previewAccessibility = stringResource(R.string.subtitles_previewAccessibility)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = previewAccessibility },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.subtitles_previewTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            when (state) {
                SubtitlePreviewState.Closed -> Unit
                is SubtitlePreviewState.Loading -> {
                    MarinerLoading(
                        contentDescription = stringResource(R.string.subtitles_previewLoading)
                    )
                    Text(
                        text = stringResource(R.string.subtitles_previewLoading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                is SubtitlePreviewState.Error -> {
                    Text(
                        text = stringResource(R.string.subtitles_previewFailed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                is SubtitlePreviewState.Loaded -> {
                    if (state.text.isBlank()) {
                        Text(
                            text = stringResource(R.string.subtitles_previewEmpty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    } else {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurface
                        )
                    }
                    if (state.truncated) {
                        Text(
                            text = stringResource(R.string.subtitles_previewTruncated),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.Warning
                        )
                    }
                }
            }
            MarinerSecondaryButton(
                text = stringResource(R.string.subtitles_previewClose),
                onClick = onClose
            )
        }
    }
}
