package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.playbackMediaColors

/**
 * Custom WebVTT subtitle overlay rendered over the player surface. Text comes
 * from cues selected in absolute content time, so HLS anchors and reanchors
 * stay aligned. Colours and spacing use shared Mariner tokens.
 */
@Composable
internal fun PlaybackSubtitleOverlay(
    text: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val display = text?.trim().orEmpty()
    if (display.isEmpty()) return
    val media = playbackMediaColors()
    val outerVerticalPadding = if (compact) MarinerSpacing.xs else MarinerSpacing.md
    val innerVerticalPadding = if (compact) MarinerSpacing.xs else MarinerSpacing.sm
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier.padding(
                horizontal = MarinerSpacing.lg,
                vertical = outerVerticalPadding
            ),
            shape = RoundedCornerShape(MarinerRadius.small),
            color = media.scrim.copy(alpha = SUBTITLE_SCRIM_ALPHA)
        ) {
            Text(
                text = display,
                style = MaterialTheme.typography.titleMedium,
                color = media.content,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(
                        horizontal = MarinerSpacing.md,
                        vertical = innerVerticalPadding
                    )
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

private const val SUBTITLE_SCRIM_ALPHA = 0.86f
