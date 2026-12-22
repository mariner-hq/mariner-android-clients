package blue.mariner.mariner.people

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
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

/** Remote headshot avatar with initials fallback; decorative inside named rows. */
@Composable
internal fun PersonInitialsAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    headshotPath: String? = null
) {
    val avatarSize = if (large) {
        MarinerSpacing.minTouchTarget * 1.5f
    } else {
        MarinerSpacing.minTouchTarget
    }
    val path = headshotPath?.trim()?.takeIf(String::isNotEmpty)
    Surface(
        modifier = modifier
            .size(avatarSize)
            .clip(CircleShape)
            .clearAndSetSemantics {},
        shape = CircleShape,
        color = MarinerPalette.SurfaceContainerHigh,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (path != null) {
                MarinerRemoteImage(
                    path = path,
                    contentDescription = null,
                    rendition = MarinerImageRendition.Avatar,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = {
                        PersonFallbackAvatar(initials = initials, large = large)
                    }
                )
            } else {
                PersonFallbackAvatar(initials = initials, large = large)
            }
        }
    }
}

@Composable
private fun PersonFallbackAvatar(initials: String, large: Boolean) {
    if (initials.isNotBlank()) {
        Text(
            text = initials,
            style = if (large) {
                MaterialTheme.typography.titleLarge
            } else {
                MaterialTheme.typography.labelLarge
            },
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
