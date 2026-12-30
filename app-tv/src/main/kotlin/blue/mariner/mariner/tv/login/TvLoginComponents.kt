package blue.mariner.mariner.tv.login

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Brush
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
        val base = MarinerPalette.Background
        val clear = base.copy(alpha = 0f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.markSize * TvLoginLayout.BRAND_HEIGHT_FACTOR)
        ) {
            PortLightHorizon(modifier = Modifier.matchParentSize(), markSize = layout.markSize)
            Box(
                Modifier.matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to base,
                            0.28f to clear,
                            0.72f to clear,
                            1f to base
                        )
                    )
                    .background(
                        Brush.verticalGradient(
                            0f to base,
                            0.18f to clear,
                            0.78f to clear,
                            1f to base
                        )
                    )
            )
        }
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
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        if (layout.isSplit) TvLoginPrivacyNote(centered = true)
    }
}

@Composable
internal fun TvLoginPrivacyNote(modifier: Modifier = Modifier, centered: Boolean = false) {
    Text(
        text = stringResource(R.string.tvLogin_selfHostedNote),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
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
    compact: Boolean,
    onChangeServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            if (!compact) {
                Text(
                    text = stringResource(R.string.tvLogin_server),
                    style = MaterialTheme.typography.labelLarge,
                    color = MarinerPalette.TextMuted
                )
            }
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
