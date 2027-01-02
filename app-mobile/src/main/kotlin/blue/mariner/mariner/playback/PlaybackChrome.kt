package blue.mariner.mariner.playback

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PlaybackMediaColors
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.design.videoShade

@Composable
internal fun PlaybackTopChrome(
    state: PlaybackUiState,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    showSettingsAction: Boolean,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    onOpenSubtitles: (() -> Unit)? = null,
    onMinimize: (() -> Unit)? = null,
    onPictureInPicture: (() -> Unit)? = null,
    onEpisode: ((EpisodeIntent) -> Unit)? = null,
    separateCaptions: Boolean = false,
    scrollState: ScrollState = rememberScrollState(),
    onContentHeightChanged: (Int) -> Unit = {}
) {
    val media = playbackMediaColors()
    Column(
        modifier.chromeBand(media, true, maxHeight, scrollState, onContentHeightChanged)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = MarinerSpacing.xl,
                    vertical = MarinerSpacing.sm
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerIconButton(
                icon = MarinerIcon.Close,
                contentDescription = stringResource(R.string.playback_close),
                onClick = onClose,
                tint = media.content
            )
            Text(
                text = state.title.trim().ifEmpty {
                    stringResource(R.string.playback_title)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = media.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            if (onMinimize != null) {
                PlayerSizeButton(onMinimize, media.content)
            }
            if (onPictureInPicture != null) {
                IconButton(
                    onClick = onPictureInPicture,
                    modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_player_pip),
                        contentDescription = stringResource(R.string.playback_pip),
                        tint = media.content
                    )
                }
            }
            if (showSettingsAction && onOpenSubtitles != null && !separateCaptions) {
                MarinerIconButton(
                    icon = MarinerIcon.Subtitles,
                    contentDescription = stringResource(R.string.playback_subtitlesSection),
                    onClick = onOpenSubtitles,
                    tint = media.content
                )
            }
            if (showSettingsAction) {
                MarinerIconButton(
                    icon = MarinerIcon.Settings,
                    contentDescription = stringResource(
                        R.string.playback_settingsOpenDescription
                    ),
                    onClick = onOpenSettings,
                    tint = media.content
                )
            }
        }
        if (onEpisode != null && (state.episodes.episode || state.episodes.lookupFailed)) {
            PlaybackEpisodeActions(state.episodes, onEpisode)
        }
        if (showSettingsAction && onOpenSubtitles != null && separateCaptions) {
            val label = stringResource(R.string.playback_subtitlesSection)
            TextButton(
                onClick = onOpenSubtitles,
                modifier = Modifier.padding(horizontal = MarinerSpacing.xl)
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .semantics { contentDescription = label }
            ) {
                MarinerIconGlyph(MarinerIcon.Subtitles, tint = media.content)
                Text(
                    label,
                    Modifier.padding(start = MarinerSpacing.sm),
                    color = media.content,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        PlaybackFallbackNotice(state = state)
    }
}

@Composable
internal fun PlaybackBottomChrome(
    state: PlaybackUiState,
    actions: PlaybackScreenCallbacks,
    scrubFraction: Float?,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    inlineSkip: Boolean = false,
    onScrubStart: () -> Unit = {},
    onScrubChange: (Float) -> Unit = {},
    onScrubCommit: (Float) -> Unit = {},
    onScrubCancel: () -> Unit = {},
    playPauseFocusRequester: FocusRequester? = null,
    scrollState: ScrollState = rememberScrollState(),
    onContentHeightChanged: (Int) -> Unit = {}
) {
    Column(
        modifier.chromeBand(
            playbackMediaColors(),
            false,
            maxHeight,
            scrollState,
            onContentHeightChanged
        )
    ) {
        PlaybackControls(
            state = state,
            onSkipMarker = actions.onSkipMarker,
            inlineSkip = inlineSkip,
            scrubFraction = scrubFraction,
            onScrubStart = onScrubStart,
            onScrubChange = onScrubChange,
            onScrubCommit = onScrubCommit,
            onScrubCancel = onScrubCancel,
            onTogglePlayPause = actions.onTogglePlayPause,
            onSeek = actions.onSeek,
            onClearSeekPreview = actions.onClearTrickplayPreview,
            onPreviousChapter = actions.onPreviousChapter,
            onNextChapter = actions.onNextChapter,
            playPauseFocusRequester = playPauseFocusRequester
        )
    }
}

private fun Modifier.chromeBand(
    media: PlaybackMediaColors,
    top: Boolean,
    maxHeight: Dp,
    scroll: ScrollState,
    onHeight: (Int) -> Unit
) = fillMaxWidth()
    .videoShade(media, top)
    .safeDrawingPadding()
    .heightIn(max = maxHeight)
    .onSizeChanged { onHeight(it.height) }
    .verticalScroll(scroll)

@Composable
internal fun BoxScope.PlaybackStatusOverlays(
    state: PlaybackUiState,
    actions: PlaybackScreenCallbacks,
    modifier: Modifier = Modifier,
    topClearance: Dp = 0.dp,
    bottomClearance: Dp = 0.dp
) {
    val resumePrompt = state.resumePrompt
    if (resumePrompt != null) {
        ScrollingOverlayHost(modifier, topClearance, bottomClearance) {
            PlaybackResumePromptOverlay(
                prompt = resumePrompt,
                onResume = actions.onResumeFromPrompt,
                onRestart = actions.onRestartFromPrompt,
                onClose = actions.onClose,
                modifier = Modifier.padding(MarinerSpacing.lg)
            )
        }
        return
    }
    when (val phase = state.phase) {
        PlaybackUiPhase.Idle, PlaybackUiPhase.Ready -> Unit
        PlaybackUiPhase.Loading -> ScrollingOverlayHost(modifier, topClearance, bottomClearance) {
            PlaybackLoadingOverlay(modifier = Modifier.padding(MarinerSpacing.lg))
        }
        PlaybackUiPhase.Buffering -> ScrollingOverlayHost(modifier, topClearance, bottomClearance) {
            PlaybackBufferingOverlay(modifier = Modifier.padding(MarinerSpacing.lg))
        }
        PlaybackUiPhase.Ended -> ScrollingOverlayHost(modifier, topClearance, bottomClearance) {
            PlaybackEndedOverlay(
                onReplay = actions.onReplay,
                modifier = Modifier.padding(MarinerSpacing.lg),
                nextUp = state.extras.nextUp.takeIf { state.extras.available },
                onPlayNext = { next ->
                    actions.onPlayNext(next.itemId, next.title.orEmpty())
                },
                onClose = actions.onClose,
                nextUpRemainingSeconds = state.extras.nextUpRemainingSeconds,
                onDismissNextUp = actions.onDismissNextUp
            )
        }
        is PlaybackUiPhase.Failed -> ScrollingOverlayHost(modifier, topClearance, bottomClearance) {
            PlaybackErrorOverlay(
                message = phase.message,
                onRetry = actions.onRetry,
                onClose = actions.onClose,
                modifier = Modifier.padding(MarinerSpacing.lg)
            )
        }
    }
}

@Composable
private fun ScrollingOverlayHost(
    modifier: Modifier,
    topClearance: Dp,
    bottomClearance: Dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .safeDrawingPadding()
            .padding(top = topClearance, bottom = bottomClearance)
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.widthIn(max = MarinerSpacing.minTouchTarget * 10),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

// Feather into the picture without reserving any of the subtitle or gesture area.
