package blue.mariner.mariner.core.design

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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

/** Profile avatars and picker choices share the same fallback during loading and failure. */
@Composable
fun MarinerAccountAvatar(
    initials: String,
    avatarKey: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val label = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    MarinerAvatar(initials, AvatarCatalog.pathFor(avatarKey), modifier.then(label), account = true)
}

/** A decorative headshot. The enclosing person row supplies the accessible name. */
@Composable
fun MarinerHeadshotAvatar(initials: String, headshotPath: String?, modifier: Modifier = Modifier) {
    MarinerAvatar(initials, headshotPath, modifier.clearAndSetSemantics {}, account = false)
}

@Composable
private fun MarinerAvatar(initials: String, path: String?, modifier: Modifier, account: Boolean) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = if (account) MarinerPalette.MaritimeInner else MarinerPalette.SurfaceContainerHigh,
        border = BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.OutlineVariant)
    ) {
        if (path.isNullOrBlank()) {
            AvatarFallback(initials, account)
        } else {
            MarinerRemoteImage(
                path = path,
                contentDescription = null,
                rendition = MarinerImageRendition.Avatar,
                modifier = Modifier.fillMaxSize(),
                placeholder = { AvatarFallback(initials, account) }
            )
        }
    }
}

@Composable
private fun AvatarFallback(initials: String, account: Boolean) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (initials.isNotBlank()) {
            Text(
                text = initials,
                style = if (account) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.labelLarge
                },
                color = if (account) MarinerPalette.PortLight else MarinerPalette.TextFoam,
                textAlign = TextAlign.Center
            )
        } else {
            PortLightMark(
                modifier = Modifier.size(MarinerSpacing.minTouchTarget),
                contentDescription = null
            )
        }
    }
}
