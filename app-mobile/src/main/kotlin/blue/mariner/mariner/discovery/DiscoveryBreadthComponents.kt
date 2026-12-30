package blue.mariner.mariner.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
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
        color = MarinerPalette.MaritimeInner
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
    categoryIcon: MarinerIcon? = null,
    rowDescription: String? = null,
    openDescription: String? = null,
    onClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val openLabel = openDescription
    val description = rowDescription
    val handleClick = onClick
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow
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
                val thumbnail = Modifier.size(MarinerSpacing.minTouchTarget)
                if (categoryIcon != null && !hasArtwork && artworkPath.isNullOrBlank()) {
                    Surface(
                        modifier = thumbnail,
                        shape = RoundedCornerShape(MarinerRadius.medium),
                        color = MarinerPalette.SurfaceContainerHigh
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            MarinerIconGlyph(
                                icon = categoryIcon,
                                modifier = Modifier.size(MarinerSpacing.xxl),
                                tint = MarinerPalette.PortLightForeground
                            )
                        }
                    }
                } else {
                    BreadthArtworkPlaceholder(
                        hasArtwork = hasArtwork,
                        artworkPath = artworkPath,
                        modifier = thumbnail
                    )
                }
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
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                    metadata?.takeIf(String::isNotBlank)?.let { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                }
            }
            action?.invoke()
        }
    }
}

@Composable
internal fun DiscoveryRowAction(
    actionText: String,
    actionDescription: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    errorMessage: String?,
    destructive: Boolean = false
) {
    MarinerSecondaryButton(
        text = actionText,
        onClick = onAction,
        enabled = actionEnabled,
        destructive = destructive,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = actionDescription }
    )
    errorMessage?.takeIf(String::isNotBlank)?.let { message ->
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.Error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}
