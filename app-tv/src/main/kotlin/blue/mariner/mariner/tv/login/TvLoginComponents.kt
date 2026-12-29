package blue.mariner.mariner.tv.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightHorizon
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton

@Composable
internal fun TvLoginBrand(layout: TvLoginLayout, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        PortLightHorizon(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.markSize * TvLoginLayout.BRAND_HEIGHT_FACTOR),
            markSize = layout.markSize
        )
        Text(
            text = stringResource(R.string.app_name),
            style = if (layout.isLargeText) {
                MaterialTheme.typography.headlineLarge
            } else {
                MaterialTheme.typography.displayLarge
            },
            color = MarinerPalette.TextFoam,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() }
        )
        Text(
            text = stringResource(R.string.tvLogin_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun TvLoginPrivacyNote(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.tvLogin_selfHostedNote),
        style = MaterialTheme.typography.bodySmall,
        color = MarinerPalette.TextMuted,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MarinerSpacing.xs)
    )
}

@Composable
internal fun TvLoginFeedback(
    message: String,
    accent: Color,
    icon: MarinerIcon,
    modifier: Modifier = Modifier,
    detail: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(vertical = MarinerSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            painter = painterResource(icon.resourceId),
            contentDescription = null,
            modifier = Modifier.size(MarinerSpacing.xxl),
            tint = accent
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = accent
            )
            detail?.let { address ->
                Text(
                    text = address,
                    style = MaterialTheme.typography.bodyMedium,
                    color = accent
                )
            }
        }
    }
}

@Composable
internal fun TvLoginServerSummary(
    serverAddress: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onChangeServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(MarinerIcon.Server.resourceId),
            contentDescription = null,
            modifier = Modifier.size(MarinerSpacing.xxl),
            tint = MarinerPalette.PortLight
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = stringResource(R.string.tvLogin_server),
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.TextMuted
            )
            Text(
                text = serverAddress,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.TextFoam
            )
        }
        TvActionButton(
            text = stringResource(R.string.tvLogin_changeServer),
            onClick = onChangeServer,
            modifier = Modifier.focusRequester(focusRequester),
            enabled = enabled,
            primary = false
        )
    }
}
