package blue.mariner.mariner.tv.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

/**
 * TV account/avatar remote image with initials and Port Light placeholder
 * fallback. Pass a localized [contentDescription] for the header avatar; picker
 * previews keep it null because the focusable choice supplies the label.
 */
@Composable
internal fun TvAccountAvatarImage(
    initials: String,
    avatarKey: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val path = TvAvatarCatalog.pathFor(avatarKey)
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .then(semanticsModifier),
        shape = CircleShape,
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (path != null) {
                MarinerRemoteImage(
                    path = path,
                    contentDescription = null,
                    rendition = MarinerImageRendition.Avatar,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = { TvAccountAvatarFallback(initials = initials) }
                )
            } else {
                TvAccountAvatarFallback(initials = initials)
            }
        }
    }
}

@Composable
private fun TvAccountAvatarFallback(initials: String) {
    if (initials.isNotBlank()) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.PortLight,
            textAlign = TextAlign.Center
        )
    } else {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentDescription = null
        )
    }
}

/** Decorative small headshot avatar with initials fallback for person rows. */
@Composable
internal fun TvHeadshotAvatar(
    initials: String,
    headshotPath: String?,
    modifier: Modifier = Modifier
) {
    val path = headshotPath?.trim()?.takeIf(String::isNotEmpty)
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clearAndSetSemantics {},
        shape = CircleShape,
        color = MarinerPalette.SurfaceContainerHigh,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (path != null) {
                MarinerRemoteImage(
                    path = path,
                    contentDescription = null,
                    rendition = MarinerImageRendition.Avatar,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = { TvHeadshotFallback(initials = initials) }
                )
            } else {
                TvHeadshotFallback(initials = initials)
            }
        }
    }
}

@Composable
private fun TvHeadshotFallback(initials: String) {
    if (initials.isNotBlank()) {
        Text(
            text = initials,
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.TextFoam,
            textAlign = TextAlign.Center
        )
    } else {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentDescription = null
        )
    }
}
