package blue.mariner.mariner.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountFormatting
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
internal fun ActivityFeedRoute(
    onBack: () -> Unit,
    viewModel: ActivityFeedViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ActivityFeedScreen(state, onBack, viewModel::loadNext, viewModel::refresh)
}

@Composable
internal fun ActivityFeedScreen(
    state: ActivityFeedState,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.widthIn(max = MarinerSpacing.maxContentWidth).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MarinerTopBar(
                title = stringResource(R.string.activity_title),
                modifier = Modifier.weight(1f),
                backContentDescription = stringResource(R.string.common_back),
                onBack = onBack
            )
            if (state.rows.isNotEmpty()) {
                MarinerIconButton(
                    icon = MarinerIcon.Refresh,
                    contentDescription = stringResource(R.string.account_refresh),
                    enabled = !state.loading,
                    onClick = onRefresh
                )
            }
        }
        LazyColumn(
            modifier = Modifier.widthIn(max = MarinerSpacing.maxContentWidth).fillMaxWidth(),
            contentPadding = PaddingValues(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            items(state.rows, key = { it.id }) { row -> ActivityEntry(row) }
            item {
                val initial = state.rows.isEmpty()
                when {
                    state.loading -> MarinerLoading(
                        contentDescription = stringResource(
                            if (initial) R.string.common_loading else R.string.common_loadingMore
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    state.failed -> MarinerInlineError(
                        message = stringResource(
                            if (initial) R.string.activity_error else R.string.activity_moreError
                        ),
                        retryText = stringResource(R.string.common_tryAgain),
                        onRetry = onNext
                    )
                    initial -> MarinerMessage(
                        title = stringResource(R.string.activity_empty),
                        message = stringResource(R.string.activity_hint),
                        modifier = Modifier.fillMaxWidth(),
                        actionText = stringResource(R.string.account_refresh),
                        onAction = onRefresh
                    )
                    state.nextPage != null -> MarinerSecondaryButton(
                        text = stringResource(R.string.common_loadMore),
                        onClick = onNext,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityEntry(row: ActivityRow) {
    val surface = MarinerPalette.SurfaceContainerLow
    val badge = MarinerPalette.SurfaceContainerHigh
    val context = LocalContext.current
    val date = remember(row.createdAt, LocalConfiguration.current) {
        AccountFormatting(context).dateTime(row.createdAt)
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(surface, RoundedCornerShape(MarinerRadius.medium))
            .semantics(mergeDescendants = true) {}
            .padding(MarinerSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MarinerIconGlyph(
            icon = row.icon,
            tint = MarinerPalette.accessibleContentFor(badge, MarinerPalette.PortLightForeground),
            modifier = Modifier.background(badge, CircleShape)
                .padding(MarinerSpacing.sm)
                .size(MarinerSpacing.xxl)
        )
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
            Text(
                text = stringResource(row.title),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.accessibleContentFor(surface, MarinerPalette.OnSurface)
            )
            Text(
                text = date ?: stringResource(R.string.activity_unknownDate),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.accessibleContentFor(surface, MarinerPalette.TextMuted)
            )
        }
    }
}
