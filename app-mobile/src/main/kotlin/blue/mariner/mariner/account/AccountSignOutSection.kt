package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * Account-local sign-out entry with an explicit confirmation. Confirmation
 * state is scoped to the signed-in account and discarded when the account
 * changes or the screen leaves composition, so a stale prompt can never sign
 * out a different session.
 */
@Composable
internal fun AccountSignOutSection(
    accountKey: String,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmationOpen by remember(accountKey) { mutableStateOf(false) }
    var submitted by remember(accountKey) { mutableStateOf(false) }
    val accountReady = accountKey.isNotBlank()
    AccountSectionCard(
        title = stringResource(R.string.account_signOutSectionTitle),
        modifier = modifier
    ) {
        MarinerSecondaryButton(
            text = stringResource(R.string.common_signOut),
            onClick = { if (!submitted && accountReady) confirmationOpen = true },
            enabled = !submitted && accountReady,
            destructive = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (confirmationOpen && !submitted) {
        AccountSignOutDialog(
            onConfirm = {
                if (!submitted) {
                    submitted = true
                    confirmationOpen = false
                    onSignOut()
                }
            },
            onDismiss = {
                if (!submitted) confirmationOpen = false
            }
        )
    }
}

@Composable
private fun AccountSignOutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(MarinerRadius.large),
            color = MarinerPalette.SurfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                Text(
                    text = stringResource(R.string.account_signOutTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.account_signOutMessage),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.account_signOutConfirm),
                    onClick = onConfirm,
                    destructive = true,
                    modifier = Modifier.fillMaxWidth()
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
