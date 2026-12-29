package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PlaybackStatusCard
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.design.videoShade
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvNoticeBanner

@Composable
internal fun TvPlaybackHeader(
    state: TvPlaybackUiState,
    horizontalInset: Dp,
    topInset: Dp,
    closeFocus: FocusRequester,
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
                    style = MaterialTheme.typography.headlineSmall,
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
                        style = MaterialTheme.typography.labelMedium,
                        color = media.mutedContent
                    )
                }
            }
            TvMediaButton(
                label = stringResource(R.string.tvPlayback_closePlayer),
                onClick = onClose,
                modifier = Modifier.focusRequester(closeFocus)
            ) { tint ->
                MarinerIconGlyph(MarinerIcon.Close, Modifier.size(MarinerSpacing.xxl), tint = tint)
            }
        }
        if (state.isFallback) {
            TvNoticeBanner(message = stringResource(R.string.tvPlayback_fallbackNotice))
        }
    }
}

@Composable
internal fun TvPlaybackStatus(
    phase: TvPlaybackUiPhase,
    replayFocus: FocusRequester,
    onReplay: () -> Unit,
    onRetry: () -> Unit
) {
    val media = playbackMediaColors()
    when (phase) {
        TvPlaybackUiPhase.Idle -> Unit
        TvPlaybackUiPhase.Loading -> PlaybackStatusCard(
            message = stringResource(R.string.tvPlayback_loading),
            loadingDescription = stringResource(R.string.tvPlayback_loadingAccessibility)
        )
        TvPlaybackUiPhase.Buffering -> PlaybackStatusCard(
            message = stringResource(R.string.tvPlayback_buffering),
            loadingDescription = stringResource(R.string.tvPlayback_bufferingAccessibility),
            compact = true
        )
        TvPlaybackUiPhase.Ended -> Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = stringResource(R.string.tvPlayback_ended),
                style = MaterialTheme.typography.titleLarge,
                color = media.content
            )
            Text(
                text = stringResource(R.string.tvPlayback_endedMessage),
                style = MaterialTheme.typography.bodyMedium,
                color = media.mutedContent
            )
            TvActionButton(
                text = stringResource(R.string.tvPlayback_replay),
                onClick = onReplay,
                modifier = Modifier.focusRequester(replayFocus)
            )
        }
        is TvPlaybackUiPhase.Failed -> TvErrorState(
            title = stringResource(R.string.tvPlayback_errorTitle),
            message = phase.message,
            onRetry = onRetry
        )
        TvPlaybackUiPhase.Ready -> Unit
    }
}
