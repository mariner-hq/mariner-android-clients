package blue.mariner.mariner.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.session.SessionSignOutFence

// Mariner v0.6.0 identity/pairing.rs, UserCode::SYMBOLS.
private const val TV_CODE_SYMBOLS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

internal fun normalizedTvCode(input: String): String? {
    val compact = input.filterNot { it.isWhitespace() || it == '-' }
    if (compact.length != 8 || compact.any { it.code > 127 }) return null
    val upper = compact.uppercase()
    if (upper.any { it !in TV_CODE_SYMBOLS }) return null
    return upper.chunked(4).joinToString("-")
}

@Composable
internal fun AccountAccessCard(
    state: AccountUiState,
    onDecide: (SessionSignOutFence, String, Boolean) -> Unit,
    onLogout: (SessionSignOutFence) -> Unit
) {
    val viewer = state.signOutFence ?: return
    val profile = state.profile ?: return
    if (profile.userId != viewer.userId || profile.serverUrl != viewer.serverUrl) return
    var connect by remember(viewer) { mutableStateOf(false) }
    var logout by remember(viewer) { mutableStateOf(false) }
    val everywhere = stringResource(R.string.account_signOutEverywhere)
    AccountSectionCard(stringResource(R.string.account_accessTitle)) {
        MarinerSecondaryButton(
            text = stringResource(R.string.account_tvConnect),
            onClick = { connect = true },
            enabled = !state.accessBusy,
            modifier = Modifier.fillMaxWidth()
        )
        MarinerSecondaryButton(
            text = everywhere,
            onClick = { logout = true },
            enabled = !state.accessBusy,
            destructive = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (state.accessBusy) {
            val label = stringResource(R.string.account_accessPending)
            AccountLoadingRow(label, label)
        }
        state.accessError?.let { AccountStatusText(it, isError = true) }
        state.accessNotice?.let { AccountStatusText(it, isError = false) }
    }
    if (connect) {
        TvCodeDialog(profile.username, onDismiss = { connect = false }) { code, approve ->
            if (connect) {
                connect = false
                onDecide(viewer, code, approve)
            }
        }
    }
    if (logout) {
        AccountConfirmationDialog(
            title = everywhere,
            message = stringResource(R.string.account_signOutEverywhereMessage, profile.username),
            confirm = everywhere,
            onConfirm = {
                if (logout) {
                    logout = false
                    onLogout(viewer)
                }
            },
            onDismiss = { logout = false }
        )
    }
}

@Composable
private fun TvCodeDialog(
    username: String,
    onDismiss: () -> Unit,
    decide: (String, Boolean) -> Unit
) {
    // Keep the short-lived code out of saved state and discard it with this dialog.
    var input by remember { mutableStateOf("") }
    var review by remember { mutableStateOf<String?>(null) }
    AccountActionDialog(stringResource(R.string.account_tvConnect), onDismiss) {
        val code = review
        if (code == null) {
            val normalized = normalizedTvCode(input)
            MarinerTextField(
                value = input,
                onValueChange = { input = it },
                label = stringResource(R.string.account_tvCode),
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
                onImeAction = { review = normalized },
                modifier = Modifier.fillMaxWidth()
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.account_tvReview),
                onClick = { review = normalized },
                enabled = normalized != null,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = code,
                style = MaterialTheme.typography.headlineMedium.copy(
                    textDirection = TextDirection.Ltr
                ),
                color = MarinerPalette.TextFoam
            )
            Text(
                text = stringResource(R.string.account_tvWarning, username),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.account_tvApprove),
                onClick = { decide(code, true) },
                modifier = Modifier.fillMaxWidth()
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.account_tvReject),
                onClick = { decide(code, false) },
                modifier = Modifier.fillMaxWidth()
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.common_back),
                onClick = { review = null },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
