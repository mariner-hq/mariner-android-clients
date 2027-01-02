package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.NativeSetting
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton

@Composable
internal fun TvPlaybackSettings(
    options: List<NativeOption>,
    onSelect: (NativeOption) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        val close = remember { FocusRequester() }
        val title = stringResource(R.string.tvPlayback_settingsTitle)
        val locale = LocalResources.current.configuration.locales[0]
        Column(
            Modifier.padding(MarinerSpacing.xxl)
                .background(
                    MarinerPalette.SurfaceContainerLow,
                    RoundedCornerShape(MarinerRadius.large)
                )
                .semantics { paneTitle = title }
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            TvActionButton(
                text = stringResource(R.string.tvCommon_close),
                modifier = Modifier.focusRequester(close),
                onClick = onDismiss
            )
            for ((setting, choices) in options.groupBy { it.setting }) {
                val section = when (setting) {
                    NativeSetting.Audio -> R.string.nativePlayer_audio
                    NativeSetting.Captions -> R.string.tvPlayback_subtitlesSection
                    NativeSetting.Speed -> R.string.nativePlayer_speed
                    NativeSetting.Quality -> R.string.nativePlayer_quality
                }
                Text(
                    stringResource(section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.semantics { heading() }
                )
                for (choice in choices) {
                    val label = choice.title(
                        locale,
                        stringResource(R.string.nativePlayer_track, choice.ordinal),
                        stringResource(R.string.nativePlayer_channels, choice.channels),
                        stringResource(R.string.tvPlayback_subtitlesOff),
                        stringResource(R.string.nativePlayer_automatic),
                        stringResource(R.string.nativePlayer_commentary),
                        stringResource(R.string.nativePlayer_audioDescription)
                    )
                    val status = stringResource(R.string.tvPlayback_subtitlesSelected)
                    TvActionButton(
                        text = if (choice.selected) "$label · $status" else label,
                        primary = choice.selected,
                        modifier = Modifier.fillMaxWidth().heightIn(
                            min = MarinerSpacing.minTouchTarget
                        )
                            .semantics { selected = choice.selected },
                        onClick = { onSelect(choice) }
                    )
                }
            }
        }
        LaunchedEffect(Unit) { close.requestFocus() }
    }
}
