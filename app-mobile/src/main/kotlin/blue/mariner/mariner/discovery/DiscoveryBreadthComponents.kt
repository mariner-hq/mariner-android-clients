package blue.mariner.mariner.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/** Shared remote artwork thumbnail with Port Light placeholder fallback. */
@Composable
internal fun BreadthArtworkPlaceholder(
    hasArtwork: Boolean,
    modifier: Modifier = Modifier,
    artworkPath: String? = null
) {
    val description = if (hasArtwork) {
        null
    } else {
        stringResource(R.string.home_noPosterDescription)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(MarinerRadius.small),
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        MarinerRemoteImage(
            path = artworkPath,
            contentDescription = description,
            rendition = MarinerImageRendition.Card,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Accessible discovery row with Port Light placeholder, wrapping text and an
 * optional per-entry action. Actions render below the text so large fonts and
 * RTL never clip the primary content.
 */
@Composable
internal fun DiscoveryActionRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    metadata: String? = null,
    hasArtwork: Boolean = false,
    artworkPath: String? = null,
    rowDescription: String? = null,
    openDescription: String? = null,
    onClick: (() -> Unit)? = null,
    actionText: String? = null,
    actionDescription: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
    errorMessage: String? = null
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val openLabel = openDescription
    val description = rowDescription
    val handleClick = onClick
    Surface(
        modifier = modifier.fillMaxWidth(),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .clip(RoundedCornerShape(MarinerRadius.small))
                    .then(
                        if (handleClick != null) {
                            Modifier.clickable(
                                role = Role.Button,
                                onClickLabel = openLabel,
                                onClick = handleClick
                            )
                        } else {
                            Modifier
                        }
                    )
                    .semantics(mergeDescendants = true) {
                        if (description != null) contentDescription = description
                    },
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BreadthArtworkPlaceholder(
                    hasArtwork = hasArtwork,
                    artworkPath = artworkPath,
                    modifier = Modifier.size(
                        width = MarinerSpacing.minTouchTarget,
                        height = MarinerSpacing.minTouchTarget
                    )
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurface
                    )
                    subtitle?.takeIf(String::isNotBlank)?.let { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                    metadata?.takeIf(String::isNotBlank)?.let { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.TextMuted
                        )
                    }
                }
            }
            if (actionText != null && onAction != null) {
                MarinerSecondaryButton(
                    text = actionText,
                    onClick = onAction,
                    enabled = actionEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (actionDescription != null) {
                                Modifier.semantics {
                                    contentDescription = actionDescription
                                }
                            } else {
                                Modifier
                            }
                        )
                )
            }
            errorMessage?.takeIf(String::isNotBlank)?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}
