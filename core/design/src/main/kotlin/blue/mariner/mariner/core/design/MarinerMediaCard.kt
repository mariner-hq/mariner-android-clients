package blue.mariner.mariner.core.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics

/**
 * Presentational media card with a Port Light artwork placeholder, wrapping text and
 * optional finite progress. When [onClick] is null the card is read-only and exposes no
 * click action or button role.
 *
 * @param artworkContentDescription optional localized description for the artwork
 * placeholder; null when artwork exists or the placeholder is decorative.
 * @param progress optional progress in 0..1; non-finite values are ignored.
 */
@Composable
fun MarinerMediaCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    artworkContentDescription: String? = null,
    progress: Float? = null,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val clampedProgress = progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    val handleClick = onClick
    val cardModifier = modifier
        .fillMaxWidth()
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .clip(shape)
        .then(
            if (handleClick != null) {
                Modifier
                    .clickable(role = Role.Button, onClick = handleClick)
                    .semantics(mergeDescendants = true) {}
            } else {
                Modifier
            }
        )
    Surface(
        modifier = cardModifier,
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                shape = RoundedCornerShape(MarinerRadius.small),
                color = MarinerPalette.MaritimeInner,
                border = BorderStroke(
                    width = MarinerSpacing.xs / 2,
                    color = MarinerPalette.OutlineVariant
                )
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    PortLightMark(
                        modifier = Modifier.size(MarinerSpacing.minTouchTarget * 2),
                        contentDescription = artworkContentDescription
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            if (clampedProgress != null) {
                LinearProgressIndicator(
                    progress = { clampedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
                        },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
    }
}
