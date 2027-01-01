package blue.mariner.mariner.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.NativeSetting
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackSettingsSheet(
    state: PlaybackUiState,
    controlsEnabled: Boolean,
    onClose: () -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onReloadSubtitles: () -> Unit,
    onManageSubtitles: () -> Unit,
    onSeekChapter: (Int) -> Unit,
    subtitlesOnly: Boolean = false,
    onNativeOption: (NativeOption) -> Unit = {}
) {
    val extras = state.extras
    val itemTitle = state.title.trim().ifEmpty {
        stringResource(R.string.detail_untitled)
    }
    val sheetTitle = stringResource(
        if (subtitlesOnly) R.string.playback_subtitlesSection else R.string.playback_settingsTitle
    )
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onClose,
        modifier = Modifier
            .testTag("playback-settings-sheet")
            .semantics { paneTitle = sheetTitle },
        sheetState = sheetState,
        sheetMaxWidth = MarinerSpacing.maxContentWidth,
        shape = RoundedCornerShape(
            topStart = MarinerRadius.large,
            topEnd = MarinerRadius.large
        ),
        containerColor = MarinerPalette.SurfaceContainerLow,
        scrimColor = BottomSheetDefaults.ScrimColor,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MarinerSpacing.xl),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sheetTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MarinerPalette.OnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            MarinerIconButton(
                icon = MarinerIcon.Close,
                contentDescription = stringResource(R.string.playback_settingsClose),
                modifier = Modifier.background(MarinerPalette.SurfaceContainerHigh, CircleShape),
                onClick = onClose
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
        ) {
            if (!controlsEnabled) {
                Text(
                    text = stringResource(R.string.playback_settingsUnavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            if (!subtitlesOnly && !extras.available) PlaybackModeDetails(state = state)
            if (!subtitlesOnly && controlsEnabled) {
                NativeOptions(state.nativeOptions, state.isLocal, onNativeOption)
            }
            val nativeCaptions = state.isLocal &&
                controlsEnabled &&
                state.nativeOptions.any { it.setting == NativeSetting.Captions }
            SubtitlesSection(
                showHeading = !subtitlesOnly && !nativeCaptions,
                extras = extras,
                itemTitle = itemTitle,
                controlsEnabled = controlsEnabled,
                onSelectSubtitle = {
                    onSelectSubtitle(it)
                    if (subtitlesOnly) onClose()
                },
                onReloadSubtitles = onReloadSubtitles,
                onManageSubtitles = onManageSubtitles
            )
            if (!subtitlesOnly) {
                ChaptersSection(
                    chapters = extras.chapters,
                    currentIndex = extras.currentChapterIndex,
                    controlsEnabled = controlsEnabled,
                    onSeekChapter = {
                        onSeekChapter(it)
                        onClose()
                    }
                )
                if (extras.available) PlaybackModeDetails(state = state)
            }
        }
    }
}

@Composable
private fun SubtitlesSection(
    showHeading: Boolean,
    extras: PlaybackExtrasUi,
    itemTitle: String,
    controlsEnabled: Boolean,
    onSelectSubtitle: (String?) -> Unit,
    onReloadSubtitles: () -> Unit,
    onManageSubtitles: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        if (showHeading) {
            Text(
                text = stringResource(R.string.playback_subtitlesSection),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
        }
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
                        enabled = controlsEnabled,
                        onClick = if (controlsEnabled) {
                            { onSelectSubtitle(null) }
                        } else {
                            null
                        },
                        modifier = Modifier.trackStyle(extras.offSubtitleSelected)
                            .semantics { contentDescription = offDescription }
                    )
                    subtitles.options.forEach { option ->
                        SubtitleOptionRow(
                            option = option,
                            enabled = controlsEnabled,
                            onSelect = { onSelectSubtitle(option.id) }
                        )
                    }
                }
                val forcedLabel = if (extras.offSubtitleSelected) {
                    extras.forcedSubtitleLabel
                        ?: subtitles.options.firstOrNull { it.forced && it.servable }?.label
                } else {
                    null
                }
                forcedLabel?.let { label ->
                    Text(
                        text = stringResource(
                            R.string.playback_subtitlesForcedWhileOff,
                            label
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                extras.subtitleFileError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error
                    )
                }
            }
        }
        if (extras.pendingSubtitleSelection) {
            Text(
                text = stringResource(R.string.playback_subtitlesQueued),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        val manageDescription = stringResource(
            R.string.playback_subtitlesManageDescription,
            itemTitle
        )
        TextButton(
            onClick = onManageSubtitles,
            modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
                .semantics { contentDescription = manageDescription }
        ) {
            MarinerIconGlyph(
                icon = MarinerIcon.Subtitles,
                tint = MarinerPalette.OnSurface,
                modifier = Modifier.size(MarinerSpacing.xl)
            )
            Text(
                stringResource(R.string.playback_subtitlesManage),
                modifier = Modifier.padding(start = MarinerSpacing.sm),
                color = MarinerPalette.OnSurface,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun SubtitleOptionRow(
    option: PlaybackSubtitleOptionUi,
    enabled: Boolean,
    onSelect: () -> Unit
) {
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
    val clickable = enabled && option.selectable
    MarinerListRow(
        title = option.label,
        modifier = Modifier.trackStyle(option.selected),
        subtitle = metadata.ifEmpty { null },
        trailingText = trailing.takeIf { option.selectable },
        enabled = clickable,
        onClick = if (clickable) onSelect else null
    )
    if (!option.selectable && trailing != null) {
        Text(
            trailing,
            modifier = Modifier.padding(horizontal = MarinerSpacing.sm),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
internal fun Modifier.trackStyle(active: Boolean): Modifier {
    val highlight = if (active) {
        background(
            MarinerPalette.PortLight.copy(alpha = 0.14f),
            RoundedCornerShape(MarinerRadius.medium)
        )
    } else {
        this
    }
    return highlight.semantics { selected = active }
}

@Composable
private fun sourceLabel(source: String): String? = when (source.trim().lowercase()) {
    "embedded" -> stringResource(R.string.playback_trackSourceEmbedded)
    "external" -> stringResource(R.string.playback_trackSourceExternal)
    "downloaded" -> stringResource(R.string.playback_trackSourceDownloaded)
    else -> source.trim().takeIf { it.isNotEmpty() }
}

@Composable
private fun ChaptersSection(
    chapters: PlaybackChaptersUi,
    currentIndex: Int,
    controlsEnabled: Boolean,
    onSeekChapter: (Int) -> Unit
) {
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
                            modifier = Modifier.trackStyle(index == currentIndex),
                            leadingContent = if (index == currentIndex) {
                                {
                                    MarinerIconGlyph(
                                        MarinerIcon.Play,
                                        tint = MarinerPalette.PortLightForeground
                                    )
                                }
                            } else {
                                null
                            },
                            trailingText = formatPlaybackTime(chapter.startMs),
                            enabled = controlsEnabled,
                            onClick = if (controlsEnabled) {
                                { onSeekChapter(index) }
                            } else {
                                null
                            }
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
