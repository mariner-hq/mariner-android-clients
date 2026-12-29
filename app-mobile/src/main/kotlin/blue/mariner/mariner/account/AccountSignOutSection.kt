package blue.mariner.mariner.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.session.SessionSignOutFence

/**
 * Account-local sign-out entry with an explicit confirmation. Confirmation
 * state is scoped to the exact nonsecret session fence (server, account and
 * generation), so same-user re-login or an account change discards stale
 * prompts. A rejected submission re-enables the action for a retry.
 */
@Composable
internal fun AccountSignOutSection(
    fence: SessionSignOutFence?,
    onSignOut: (SessionSignOutFence) -> Boolean,
    modifier: Modifier = Modifier
) {
    var confirmationOpen by remember(fence) { mutableStateOf(false) }
    var submitted by remember(fence) { mutableStateOf(false) }
    val accountReady = fence != null
    AccountSectionCard(
        title = stringResource(R.string.account_signOutSectionTitle),
        modifier = modifier
    ) {
        MarinerSecondaryButton(
            text = stringResource(R.string.common_signOut),
            onClick = { if (!submitted && fence != null) confirmationOpen = true },
            enabled = !submitted && accountReady,
            destructive = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (confirmationOpen && !submitted && fence != null) {
        AccountConfirmationDialog(
            title = stringResource(R.string.account_signOutTitle),
            message = stringResource(R.string.account_signOutMessage),
            confirm = stringResource(R.string.account_signOutConfirm),
            onConfirm = {
                if (!submitted) {
                    submitted = true
                    confirmationOpen = false
                    if (!onSignOut(fence)) submitted = false
                }
            },
            onDismiss = {
                if (!submitted) confirmationOpen = false
            }
        )
    }
}
