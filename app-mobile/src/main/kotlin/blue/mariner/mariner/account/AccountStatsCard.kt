package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Watch statistics with localized metrics, six-month chart and stale-data error retry. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountStatsCard(
    stats: AccountStatsUi?,
    isLoading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    AccountSectionCard(
        title = stringResource(R.string.account_statsTitle),
        modifier = modifier
    ) {
        if (stats == null) {
            if (isLoading || error == null) {
                val loading = stringResource(R.string.account_statsLoading)
                AccountLoadingRow(text = loading, description = loading)
            } else {
                MarinerInlineError(
                    message = error,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetry
                )
            }
            return@AccountSectionCard
        }
        if (stats.isEmpty) {
            Text(
                text = stringResource(R.string.account_statsEmpty),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                StatTile(
                    value = stats.completedItems,
                    label = stringResource(R.string.account_statsCompleted)
                )
                StatTile(
                    value = stats.plays,
                    label = stringResource(R.string.account_statsPlays)
                )
                StatTile(
                    value = stats.watchedTime,
                    label = stringResource(R.string.account_statsWatchTime)
                )
            }
            if (stats.monthly.isNotEmpty()) {
                MonthlyChart(entries = stats.monthly)
            }
        }
        if (error != null) {
            MarinerInlineError(
                message = error,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry
            )
        }
    }
}

@Composable
private fun StatTile(value: String, label: String) {
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.TextMuted
        )
    }
}

@Composable
private fun MonthlyChart(entries: List<AccountMonthlyStatUi>) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Text(
            text = stringResource(R.string.account_statsLastSixMonths),
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.TextMuted
        )
        entries.forEach { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {
                        contentDescription = entry.accessibilityLabel
                    },
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.monthLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurface
                    )
                    Text(
                        text = entry.durationLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.TextMuted
                    )
                }
                LinearProgressIndicator(
                    progress = { entry.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs),
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
    }
}
