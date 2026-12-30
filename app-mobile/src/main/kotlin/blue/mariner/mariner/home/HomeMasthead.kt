package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

private val MastheadOverMediaContainerAlpha = 0.34f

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
    val titleStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
    val title = stringResource(R.string.home_title)
    val refresh = stringResource(R.string.home_refresh)
    val measurer = rememberTextMeasurer()
    val markSize = MarinerSpacing.xxl + MarinerSpacing.sm
    val titleWidth = measurer.measure(title, titleStyle).size.width
    val labelWidth = measurer.measure(refresh, MaterialTheme.typography.labelLarge).size.width
    val minimumWidth = with(LocalDensity.current) { (titleWidth + labelWidth).toDp() } +
        markSize + MarinerSpacing.sm * 3 + MarinerSpacing.xxl + MarinerSpacing.md * 2
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = MarinerSpacing.sm,
                bottom = MarinerSpacing.sm
            )
    ) {
        val showLabel = maxWidth >= minimumWidth
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            PortLightMark(modifier = Modifier.size(markSize).testTag("home-mark"))
            Text(
                text = title,
                style = titleStyle,
                color = if (overMedia) overMediaContent else MarinerPalette.TextFoam,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            RefreshAction(
                enabled = refreshEnabled,
                label = refresh.takeIf { showLabel },
                description = refreshDescription,
                onRefresh = onRefresh,
                overMedia = overMedia,
                overMediaLightTheme = isLight
            )
        }
    }
}

@Composable
private fun RefreshAction(
    enabled: Boolean,
    label: String?,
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
    Row(
        modifier = Modifier
            .sizeIn(
                minWidth = MarinerSpacing.minTouchTarget,
                minHeight = MarinerSpacing.minTouchTarget
            )
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onRefresh)
            .semantics { contentDescription = description }
            .padding(horizontal = MarinerSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeRefreshIcon(tint = iconTint)
        if (label != null) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = iconTint)
        }
    }
}
