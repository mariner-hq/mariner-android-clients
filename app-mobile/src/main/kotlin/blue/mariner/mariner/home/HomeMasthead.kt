package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

private val MastheadOverMediaContainerAlpha = 0.34f
private const val MASTHEAD_TITLE_TRACKING_EM = 0.02f

/** Quiet Home masthead shared by state views and the artwork-overlay hero. */
@Composable
internal fun HomeMasthead(
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    overMedia: Boolean = false,
    horizontalPadding: Dp = MarinerSpacing.xl
) {
    val refreshDescription = stringResource(R.string.home_refreshDescription)
    val isLight = LocalMarinerThemeSnapshot.current.isLight
    val overMediaContent = if (isLight) MarinerPalette.TextFoam else MarinerPalette.OnMedia
    val titleStyle = MaterialTheme.typography.titleLarge.copy(
        fontWeight = FontWeight.SemiBold,
        letterSpacing = MASTHEAD_TITLE_TRACKING_EM.em,
        shadow = if (overMedia) {
            Shadow(
                color = MarinerPalette.OverlayScrim,
                offset = Offset(0f, 1f),
                blurRadius = 5f
            )
        } else {
            null
        }
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = MarinerSpacing.sm,
                bottom = MarinerSpacing.sm
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.xxl + MarinerSpacing.sm),
            contentDescription = null
        )
        Text(
            text = stringResource(R.string.home_title),
            style = titleStyle,
            color = if (overMedia) overMediaContent else MarinerPalette.TextFoam,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        RefreshAction(
            enabled = refreshEnabled,
            description = refreshDescription,
            onRefresh = onRefresh,
            overMedia = overMedia,
            overMediaLightTheme = isLight
        )
    }
}

@Composable
private fun RefreshAction(
    enabled: Boolean,
    description: String,
    onRefresh: () -> Unit,
    overMedia: Boolean,
    overMediaLightTheme: Boolean
) {
    val tint = when {
        !overMedia -> MarinerPalette.TextFoam
        overMediaLightTheme -> MarinerPalette.TextFoam
        else -> MarinerPalette.OnMedia
    }
    val iconTint = if (enabled) tint else MarinerPalette.TextMuted
    val container = if (overMedia) {
        if (overMediaLightTheme) {
            MarinerPalette.Background.copy(alpha = 0.72f)
        } else {
            MarinerPalette.OverlayScrim.copy(alpha = MastheadOverMediaContainerAlpha)
        }
    } else {
        MarinerPalette.SurfaceContainer
    }
    IconButton(
        onClick = onRefresh,
        enabled = enabled,
        modifier = Modifier
            .size(MarinerSpacing.minTouchTarget)
            .clip(CircleShape)
            .background(container)
            .semantics { contentDescription = description },
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = iconTint,
            disabledContentColor = MarinerPalette.TextMuted
        )
    ) {
        HomeRefreshIcon(tint = iconTint)
    }
}
