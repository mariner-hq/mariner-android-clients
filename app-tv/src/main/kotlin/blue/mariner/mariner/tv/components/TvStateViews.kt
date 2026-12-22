package blue.mariner.mariner.tv.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R

@Composable
fun TvLoadingState(
    message: String,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.tvCommon_loadingAccessibility)
) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = contentDescription)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TvErrorState(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryText: String = stringResource(R.string.tvCommon_retry)
) {
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(message) {
        retryFocus.requestFocus()
    }
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentDescription = null
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
        TvActionButton(
            text = retryText,
            onClick = onRetry,
            modifier = Modifier.focusRequester(retryFocus)
        )
    }
}

@Composable
fun TvEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val actionFocus = remember { FocusRequester() }
    LaunchedEffect(title, message, actionText, onAction != null) {
        if (actionText != null && onAction != null) {
            actionFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentDescription = null
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionText != null && onAction != null) {
            TvActionButton(
                text = actionText,
                onClick = onAction,
                modifier = Modifier.focusRequester(actionFocus)
            )
        }
    }
}

@Composable
fun TvNoticeBanner(
    message: String,
    modifier: Modifier = Modifier,
    accent: Color = MarinerPalette.PortLight
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(width = MarinerSpacing.xs / 2, color = accent)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
            modifier = Modifier.padding(MarinerSpacing.md)
        )
    }
}
