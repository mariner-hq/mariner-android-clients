package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState

@Composable
internal fun PlaybackSettingsPanel(
    extras: PlaybackExtrasUi,
    onClose: () -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onReloadSubtitles: () -> Unit,
    onManageSubtitles: () -> Unit,
    onSeekChapter: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.sm),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
                Text(
                    text = stringResource(R.string.playback_settingsTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.semantics { heading() }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_settingsClose),
                    onClick = onClose
                )
            }
            SubtitlesSection(
                extras = extras,
                onSelectSubtitle = onSelectSubtitle,
                onReloadSubtitles = onReloadSubtitles,
                onManageSubtitles = onManageSubtitles
            )
            ChaptersSection(extras.chapters, onSeekChapter = onSeekChapter)
        }
    }
}

@Composable
private fun SubtitlesSection(
    extras: PlaybackExtrasUi,
    onSelectSubtitle: (String?) -> Unit,
    onReloadSubtitles: () -> Unit,
    onManageSubtitles: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Text(
            text = stringResource(R.string.playback_subtitlesSection),
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.semantics { heading() }
        )
        when (val subtitles = extras.subtitles) {
            PlaybackSubtitlesUi.Unavailable -> Unit
            PlaybackSubtitlesUi.Loading -> {
                MarinerLoading(
                    contentDescription = stringResource(
                        R.string.playback_subtitlesLoadingAccessibility
                    )
                )
                Text(
                    text = stringResource(R.string.playback_subtitlesLoading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            is PlaybackSubtitlesUi.Error -> {
                Text(
                    text = stringResource(R.string.playback_subtitlesFailed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.Error
                )
                Text(
                    text = subtitles.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_tryAgain),
                    onClick = onReloadSubtitles
                )
            }
            is PlaybackSubtitlesUi.Loaded -> {
                if (subtitles.options.isEmpty()) {
                    Text(
                        text = stringResource(R.string.playback_subtitlesEmpty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                } else {
                    val offDescription = stringResource(R.string.playback_subtitlesOffDescription)
                    MarinerListRow(
                        title = stringResource(R.string.playback_subtitlesOff),
                        trailingText = if (extras.offSubtitleSelected) {
                            stringResource(R.string.playback_subtitlesSelected)
                        } else {
                            null
                        },
                        onClickLabel = offDescription,
                        onClick = { onSelectSubtitle(null) },
                        modifier = Modifier.semantics { contentDescription = offDescription }
                    )
                    subtitles.options.forEach { option ->
                        SubtitleOptionRow(
                            option = option,
                            onSelect = { onSelectSubtitle(option.id) }
                        )
                    }
                }
            }
        }
        val manageDescription = stringResource(R.string.playback_subtitlesManageDescription)
        MarinerSecondaryButton(
            text = stringResource(R.string.playback_subtitlesManage),
            onClick = onManageSubtitles,
            modifier = Modifier.semantics { contentDescription = manageDescription }
        )
    }
}

@Composable
private fun SubtitleOptionRow(option: PlaybackSubtitleOptionUi, onSelect: () -> Unit) {
    val resources = LocalResources.current
    val parts = buildList {
        option.language?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        if (option.format.isNotBlank()) add(option.format)
        sourceLabel(option.source)?.let(::add)
        if (!option.servable && option.burnable) {
            add(resources.getString(R.string.playback_trackBurnInOnly))
        }
        if (option.forced) add(resources.getString(R.string.playback_trackFlagForced))
        if (option.hearingImpaired) {
            add(resources.getString(R.string.playback_trackFlagHearingImpaired))
        }
        if (option.isDefault) add(resources.getString(R.string.playback_trackFlagDefault))
    }
    val metadata = parts.fold("") { acc, part ->
        if (acc.isEmpty()) {
            part
        } else {
            resources.getString(
                R.string.playback_trackMetadataSeparator,
                acc,
                part
            )
        }
    }
    val trailing = when {
        option.selected -> resources.getString(R.string.playback_subtitlesSelected)
        !option.selectable &&
            option.unavailableReason ==
            PlaybackSubtitleUnavailableReason.BurnInRequiresHls ->
            resources.getString(R.string.playback_trackBurnInRequiresHls)
        !option.selectable -> resources.getString(R.string.playback_trackUnsupported)
        else -> null
    }
    MarinerListRow(
        title = option.label,
        subtitle = metadata.ifEmpty { null },
        trailingText = trailing,
        onClick = if (option.selectable) onSelect else null
    )
}

@Composable
private fun sourceLabel(source: String): String? = when (source.trim().lowercase()) {
    "embedded" -> stringResource(R.string.playback_trackSourceEmbedded)
    "external" -> stringResource(R.string.playback_trackSourceExternal)
    "downloaded" -> stringResource(R.string.playback_trackSourceDownloaded)
    else -> source.trim().takeIf { it.isNotEmpty() }
}

@Composable
private fun ChaptersSection(chapters: PlaybackChaptersUi, onSeekChapter: (Int) -> Unit) {
    when (chapters) {
        PlaybackChaptersUi.Unavailable -> Unit
        PlaybackChaptersUi.Loading -> Column(
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.playback_chaptersTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            MarinerLoading(
                contentDescription = stringResource(R.string.playback_chaptersLoading)
            )
            Text(
                text = stringResource(R.string.playback_chaptersLoading),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        is PlaybackChaptersUi.Failed -> ChapterStatus(
            message = stringResource(R.string.playback_chaptersFailed),
            detail = chapters.message
        )
        is PlaybackChaptersUi.Loaded -> {
            if (chapters.chapters.isEmpty()) {
                val status = when {
                    chapters.analysisPending -> stringResource(R.string.playback_chaptersPending)
                    chapters.analysis == PlaybackMarkerAnalysisState.Failed ->
                        stringResource(R.string.playback_chaptersFailed)
                    else -> stringResource(R.string.playback_chaptersEmpty)
                }
                ChapterStatus(message = status)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
                    Text(
                        text = stringResource(R.string.playback_chaptersTitle),
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    chapters.chapters.forEachIndexed { index, chapter ->
                        val title = chapter.title?.trim()?.takeIf { it.isNotEmpty() }
                            ?: stringResource(R.string.playback_chapterNumber, index + 1)
                        MarinerListRow(
                            title = title,
                            trailingText = formatPlaybackTime(chapter.startMs),
                            onClick = { onSeekChapter(index) }
                        )
                    }
                    if (chapters.analysisPending) {
                        Text(
                            text = stringResource(R.string.playback_chaptersPending),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterStatus(message: String, detail: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
        Text(
            text = stringResource(R.string.playback_chaptersTitle),
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.OnSurfaceVariant
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.TextMuted
            )
        }
    }
}
