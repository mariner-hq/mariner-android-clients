package blue.mariner.mariner.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * One compact, localized Browse failure row with a single actionable retry.
 * The concise visible label names the failed operation while the full
 * localized guidance remains the accessible announcement and description.
 */
@Composable
internal fun BrowseRecoveryBar(
    visibleMessage: String,
    accessibilityMessage: String,
    retryText: String,
    retryActionDescription: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryModifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.Error
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = visibleMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.Error,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = MarinerSpacing.xs)
                    .semantics {
                        contentDescription = accessibilityMessage
                        liveRegion = LiveRegionMode.Polite
                    }
            )
            BrowseRecoveryRetryButton(
                text = retryText,
                actionDescription = retryActionDescription,
                onClick = onRetry,
                modifier = retryModifier
            )
        }
    }
}

@Composable
private fun BrowseRecoveryRetryButton(
    text: String,
    actionDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Box(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .widthIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .clickable(
                role = Role.Button,
                onClickLabel = actionDescription,
                onClick = onClick
            )
            .semantics { contentDescription = actionDescription }
            .padding(
                horizontal = MarinerSpacing.md,
                vertical = MarinerSpacing.xs
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.PortLightForeground
        )
    }
}
