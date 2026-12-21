package blue.mariner.mariner.playback

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun PlaybackTrickplayPreviewCard(
    preview: PlaybackTrickplayPreviewUi,
    modifier: Modifier = Modifier
) {
    val timeText = formatPlaybackTime(preview.timestampMs)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer
    ) {
        when (preview) {
            is PlaybackTrickplayPreviewUi.Loading -> Row(
                modifier = Modifier.padding(MarinerSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerLoading(
                    contentDescription = stringResource(R.string.playback_trickplayLoading)
                )
                Column {
                    Text(
                        text = stringResource(R.string.playback_trickplayLoading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurface
                    )
                }
            }
            is PlaybackTrickplayPreviewUi.Ready -> Column(
                modifier = Modifier.padding(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                val description = stringResource(
                    R.string.playback_trickplayPreviewDescription,
                    timeText
                )
                Image(
                    bitmap = preview.image,
                    contentDescription = description,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(MarinerSpacing.minTouchTarget * 3)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(MarinerRadius.small))
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            is PlaybackTrickplayPreviewUi.Failed -> Column(
                modifier = Modifier.padding(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.playback_trickplayUnavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            }
        }
    }
}
