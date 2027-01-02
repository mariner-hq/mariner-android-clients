package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PlaybackStatusCard
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.design.videoShade
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState

@Composable
internal fun TvPlaybackHeader(
    state: TvPlaybackUiState,
    horizontalInset: Dp,
    topInset: Dp,
    closeFocus: FocusRequester,
    settingsFocus: FocusRequester,
    onSettings: (() -> Unit)?,
    onClose: () -> Unit
) {
    val media = playbackMediaColors()
    Column(
        modifier = Modifier.fillMaxWidth().videoShade(media, top = true)
            .padding(start = horizontalInset, end = horizontalInset, top = topInset),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = state.title.ifBlank { stringResource(R.string.tvPlayback_title) },
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    color = media.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                state.mode?.let { mode ->
                    Text(
                        text = stringResource(
                            if (mode == PlaybackMode.Hls) {
                                R.string.tvPlayback_modeAdaptive
                            } else {
                                R.string.tvPlayback_modeDirect
                            }
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = media.mutedContent
                    )
                }
            }
            if (onSettings != null) {
                TvMediaButton(
                    label = stringResource(R.string.tvPlayback_settingsTitle),
                    onClick = onSettings,
                    modifier = Modifier.focusRequester(settingsFocus)
                ) { tint ->
                    MarinerIconGlyph(
                        MarinerIcon.Settings,
                        Modifier.size(MarinerSpacing.xxl),
                        tint = tint
                    )
                }
            }
            TvMediaButton(
                label = stringResource(R.string.tvPlayback_closePlayer),
                visibleLabel = stringResource(R.string.tvCommon_close),
                onClick = onClose,
                modifier = Modifier.focusRequester(closeFocus)
            ) { tint ->
                MarinerIconGlyph(MarinerIcon.Close, Modifier.size(MarinerSpacing.xxl), tint = tint)
            }
        }
        if (state.isFallback) {
            Text(
                stringResource(R.string.tvPlayback_fallbackNotice),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge,
                color = media.content
            )
        }
    }
}

@Composable
internal fun TvPlaybackStatus(
    phase: TvPlaybackUiPhase,
    replayFocus: FocusRequester,
    onReplay: () -> Unit,
    onRetry: () -> Unit,
    nextUp: @Composable () -> Unit
) {
    val panel = Modifier.widthIn(max = MarinerSpacing.maxContentWidth)
        .background(MarinerPalette.SurfaceContainerLow, RoundedCornerShape(MarinerRadius.large))
        .verticalScroll(rememberScrollState())
        .padding(MarinerSpacing.md)
    when (phase) {
        TvPlaybackUiPhase.Idle -> Unit
        TvPlaybackUiPhase.Loading -> PlaybackStatusCard(
            message = stringResource(R.string.tvPlayback_loading),
            compact = true,
            loadingDescription = stringResource(R.string.tvPlayback_loadingAccessibility)
        )
        TvPlaybackUiPhase.Buffering -> PlaybackStatusCard(
            message = stringResource(R.string.tvPlayback_buffering),
            loadingDescription = stringResource(R.string.tvPlayback_bufferingAccessibility),
            compact = true
        )
        TvPlaybackUiPhase.Ended -> Column(
            modifier = panel.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = stringResource(R.string.tvPlayback_ended),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
                textAlign = TextAlign.Center,
                color = MarinerPalette.OnSurface
            )
            Text(
                text = stringResource(R.string.tvPlayback_endedMessage),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MarinerPalette.OnSurfaceVariant
            )
            TvActionButton(
                text = stringResource(R.string.tvPlayback_replay),
                onClick = onReplay,
                modifier = Modifier.focusRequester(replayFocus)
            )
            nextUp()
        }
        is TvPlaybackUiPhase.Failed -> TvErrorState(
            modifier = panel,
            title = stringResource(R.string.tvPlayback_errorTitle),
            message = phase.message,
            onRetry = onRetry
        )
        TvPlaybackUiPhase.Ready -> Unit
    }
}
