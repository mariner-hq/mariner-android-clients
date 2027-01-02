package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.NativeSetting

@Composable
internal fun NativeOptions(
    options: List<NativeOption>,
    local: Boolean,
    onSelect: (NativeOption) -> Unit
) {
    val resources = LocalResources.current
    for ((setting, choices) in options.groupBy { it.setting }) {
        // Online subtitles are managed by the server-backed renderer below.
        if (setting == NativeSetting.Captions && !local) continue
        val heading = when (setting) {
            NativeSetting.Audio -> R.string.nativePlayer_audio
            NativeSetting.Captions -> R.string.playback_subtitlesSection
            NativeSetting.Speed -> R.string.nativePlayer_speed
            NativeSetting.Quality -> R.string.nativePlayer_quality
        }
        Text(
            stringResource(heading),
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.semantics { heading() }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
            for (choice in choices) {
                val title = choice.title(
                    resources.configuration.locales[0],
                    stringResource(R.string.nativePlayer_track, choice.ordinal),
                    stringResource(R.string.nativePlayer_channels, choice.channels),
                    stringResource(R.string.playback_subtitlesOff),
                    stringResource(R.string.nativePlayer_automatic),
                    stringResource(R.string.nativePlayer_commentary),
                    stringResource(R.string.nativePlayer_audioDescription)
                )
                if (setting == NativeSetting.Speed || setting == NativeSetting.Quality) {
                    TextButton(
                        modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
                            .trackStyle(choice.selected),
                        onClick = { onSelect(choice) }
                    ) {
                        if (choice.selected) {
                            MarinerIconGlyph(MarinerIcon.Check, tint = MarinerPalette.OnSurface)
                        }
                        Text(title, color = MarinerPalette.OnSurface)
                    }
                } else {
                    MarinerListRow(
                        title = title,
                        modifier = Modifier.trackStyle(choice.selected),
                        trailingText = if (choice.selected) {
                            stringResource(R.string.playback_subtitlesSelected)
                        } else {
                            null
                        },
                        onClick = { onSelect(choice) }
                    )
                }
            }
        }
    }
}
