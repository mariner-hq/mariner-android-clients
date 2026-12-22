package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/** Owns session list states, current badge and non-current revoke confirmation. */
@Composable
internal fun AccountSessionsCard(
    state: AccountUiState,
    onRetry: () -> Unit,
    onRevoke: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var revokeTarget by remember { mutableStateOf<AccountSessionUi?>(null) }
    LaunchedEffect(state.sessions) {
        if (revokeTarget != null && state.sessions.none { it.id == revokeTarget?.id }) {
            revokeTarget = null
        }
    }
    AccountSectionCard(
        title = stringResource(R.string.account_sessionsTitle),
        modifier = modifier
    ) {
        val error = state.sessionsError ?: state.sessionsActionError
        if (!state.sessionsLoaded && state.sessions.isEmpty()) {
            if (state.sessionsLoading || error == null) {
                val loading = stringResource(R.string.common_loading)
                AccountLoadingRow(text = loading, description = loading)
            } else {
                SessionRetry(error = error, onRetry = onRetry)
            }
            return@AccountSectionCard
        }
        if (state.sessions.isEmpty()) {
            Text(
                text = stringResource(R.string.account_sessionsEmpty),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        } else {
            state.sessions.forEach { session ->
                val busy = session.id in state.busySessionIds
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.TextFoam
                    )
                    session.currentLabel?.let { label ->
                        Surface(
                            shape = RoundedCornerShape(MarinerRadius.small),
                            color = MarinerPalette.SurfaceContainerHigh
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MarinerPalette.PortLight,
                                modifier = Modifier.padding(
                                    horizontal = MarinerSpacing.sm,
                                    vertical = MarinerSpacing.xs
                                )
                            )
                        }
                    }
                    session.metadataLabel?.let { metadata ->
                        Text(
                            text = metadata,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.TextMuted
                        )
                    }
                    Text(
                        text = session.accountLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    Text(
                        text = session.createdLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    Text(
                        text = session.lastSeenLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    Text(
                        text = session.expiresLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    if (busy) {
                        Text(
                            text = stringResource(R.string.account_sessionBusy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.PortLight,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                    if (session.canRevoke && !session.isCurrent) {
                        val description = stringResource(
                            R.string.account_revokeSessionDescription,
                            session.title
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.account_revokeSession),
                            onClick = { revokeTarget = session },
                            enabled = !busy,
                            destructive = true,
                            modifier = Modifier.semantics {
                                contentDescription = description
                            }
                        )
                    }
                }
            }
        }
        if (error != null && state.sessionsLoaded) {
            SessionRetry(error = error, onRetry = onRetry)
        }
    }

    revokeTarget?.let { target ->
        val busy = target.id in state.busySessionIds
        AlertDialog(
            onDismissRequest = { if (!busy) revokeTarget = null },
            title = { Text(text = stringResource(R.string.account_revokeSessionTitle)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.account_revokeSessionMessage,
                        target.title
                    )
                )
            },
            confirmButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.account_revokeConfirm),
                    onClick = {
                        revokeTarget = null
                        onRevoke(target.id)
                    },
                    enabled = !busy,
                    destructive = true
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { revokeTarget = null },
                    enabled = !busy
                )
            }
        )
    }
}

@Composable
private fun SessionRetry(error: String, onRetry: () -> Unit) {
    MarinerInlineError(
        message = error,
        retryText = stringResource(R.string.common_tryAgain),
        onRetry = onRetry
    )
}
