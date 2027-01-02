package blue.mariner.mariner.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Reattaches only the surface. The retained playback owner still handles lifecycle and saves. */
@Composable
internal fun MiniPlayerRoute(
    viewModel: PlaybackViewModel,
    onRestore: () -> Unit,
    onClose: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MiniPlayer(state, viewModel::togglePlayPause, onRestore, onClose) { modifier ->
        PlaybackSurface(viewModel.playbackEngine, modifier)
    }
}

@Composable
internal fun MiniPlayer(
    state: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    video: @Composable (Modifier) -> Unit
) {
    val title = state.title.trim().ifEmpty { stringResource(R.string.playback_title) }
    val restore = stringResource(R.string.playback_restore, title)
    val status = when (state.phase) {
        PlaybackUiPhase.Ended -> R.string.playback_ended
        is PlaybackUiPhase.Failed -> R.string.playback_errorTitle
        PlaybackUiPhase.Loading, PlaybackUiPhase.Idle -> R.string.playback_loading
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().background(MarinerPalette.SurfaceContainerHigh)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .padding(horizontal = MarinerSpacing.sm, vertical = MarinerSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = MarinerSpacing.minTouchTarget)
                .clickable(role = Role.Button, onClick = onRestore)
                .semantics { contentDescription = restore },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            val height = MarinerSpacing.minTouchTarget
            Box(Modifier.size(height * (16f / 9f), height)) {
                video(Modifier.matchParentSize())
                // Keep taps on the Media3 view within the same restore action.
                Box(
                    Modifier.matchParentSize().pointerInput(onRestore) {
                        detectTapGestures { onRestore() }
                    }
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MarinerPalette.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (status != null) {
                    Text(
                        stringResource(status),
                        style = MaterialTheme.typography.labelMedium,
                        color = MarinerPalette.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                painterResource(R.drawable.ic_player_minimize),
                contentDescription = null,
                modifier = Modifier.size(MarinerSpacing.xxl).rotate(180f),
                tint = MarinerPalette.OnSurface
            )
        }
        if (status == null) {
            MarinerIconButton(
                icon = if (state.isPlaying) MarinerIcon.Pause else MarinerIcon.Play,
                contentDescription = stringResource(
                    if (state.isPlaying) R.string.playback_pause else R.string.playback_play
                ),
                onClick = onTogglePlayPause
            )
        }
        MarinerIconButton(
            icon = MarinerIcon.Close,
            contentDescription = stringResource(R.string.playback_miniClose),
            onClick = onClose
        )
    }
}

@Composable
internal fun PlayerSizeButton(onMinimize: () -> Unit, tint: Color) {
    IconButton(onClick = onMinimize, modifier = Modifier.size(MarinerSpacing.minTouchTarget)) {
        Icon(
            painterResource(R.drawable.ic_player_minimize),
            contentDescription = stringResource(R.string.playback_minimize),
            modifier = Modifier.size(MarinerSpacing.xxl),
            tint = tint
        )
    }
}
