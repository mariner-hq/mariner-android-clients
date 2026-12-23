package blue.mariner.mariner.playback

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun PlaybackTopChrome(
    state: PlaybackUiState,
    actions: PlaybackScreenActions,
    showSettingsAction: Boolean,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    onContentHeightChanged: (Int) -> Unit = {}
) {
    val media = playbackMediaColors()
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            media.scrim.copy(alpha = TOP_SCRIM_EDGE_ALPHA),
                            media.scrim.copy(alpha = PLAYBACK_CHROME_MIN_SCRIM_ALPHA)
                        )
                    )
                )
                .safeDrawingPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .onSizeChanged { onContentHeightChanged(it.height) }
                    .verticalScroll(scrollState)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = MarinerSpacing.lg,
                            vertical = MarinerSpacing.xs
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    MarinerIconButton(
                        icon = MarinerIcon.Close,
                        contentDescription = stringResource(R.string.playback_close),
                        onClick = actions.onClose,
                        tint = media.content
                    )
                    Text(
                        text = state.title.trim().ifEmpty {
                            stringResource(R.string.playback_title)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = media.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                    if (showSettingsAction) {
                        MarinerIconButton(
                            icon = MarinerIcon.Settings,
                            contentDescription = stringResource(
                                R.string.playback_settingsOpenDescription
                            ),
                            onClick = actions.extras.onOpenSettings,
                            tint = media.content
                        )
                    }
                }
                PlaybackFallbackNotice(state = state)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CHROME_SCRIM_FADE_EXTENT)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            media.scrim.copy(alpha = PLAYBACK_CHROME_MIN_SCRIM_ALPHA),
                            media.scrim.copy(alpha = 0f)
                        )
                    )
                )
        )
    }
}

@Composable
internal fun PlaybackBottomChrome(
    state: PlaybackUiState,
    actions: PlaybackScreenActions,
    scrubFraction: Float?,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    onScrubStart: () -> Unit = {},
    onScrubChange: (Float) -> Unit = {},
    onScrubCommit: (Float) -> Unit = {},
    onScrubCancel: () -> Unit = {},
    playPauseFocusRequester: FocusRequester? = null,
    scrollState: ScrollState = rememberScrollState(),
    onContentHeightChanged: (Int) -> Unit = {}
) {
    val media = playbackMediaColors()
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CHROME_SCRIM_FADE_EXTENT)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            media.scrim.copy(alpha = 0f),
                            media.scrim.copy(alpha = PLAYBACK_CHROME_MIN_SCRIM_ALPHA)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            media.scrim.copy(alpha = PLAYBACK_CHROME_MIN_SCRIM_ALPHA),
                            media.scrim.copy(alpha = BOTTOM_SCRIM_EDGE_ALPHA)
                        )
                    )
                )
                .safeDrawingPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .onSizeChanged { onContentHeightChanged(it.height) }
                    .verticalScroll(scrollState)
            ) {
                PlaybackControls(
                    state = state,
                    scrubFraction = scrubFraction,
                    onScrubStart = onScrubStart,
                    onScrubChange = onScrubChange,
                    onScrubCommit = onScrubCommit,
                    onScrubCancel = onScrubCancel,
                    onTogglePlayPause = actions.onTogglePlayPause,
                    onSeek = actions.onSeek,
                    onClearSeekPreview = actions.onClearTrickplayPreview,
                    onPreviousChapter = actions.extras.onPreviousChapter,
                    onNextChapter = actions.extras.onNextChapter,
                    playPauseFocusRequester = playPauseFocusRequester
                )
                PlaybackPlayerExtras(state = state, actions = actions.extras)
            }
        }
    }
}

@Composable
internal fun BoxScope.PlaybackStatusOverlays(
    state: PlaybackUiState,
    actions: PlaybackScreenActions,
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
        content()
    }
}

private const val TOP_SCRIM_EDGE_ALPHA = 0.88f
private const val BOTTOM_SCRIM_EDGE_ALPHA = 0.88f
private val CHROME_SCRIM_FADE_EXTENT = MarinerSpacing.xxl
