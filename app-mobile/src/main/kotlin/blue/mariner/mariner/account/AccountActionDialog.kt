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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/** Some translations use the same short verb for both Revoke and Cancel. */
@Composable
internal fun revokeLabel(action: String): String {
    val confirm = stringResource(R.string.account_revokeConfirm)
    return if (confirm == stringResource(R.string.common_cancel)) action else confirm
}

/** Scroll the entire prompt so a long title or action cannot displace the message. */
@Composable
internal fun AccountActionDialog(
    title: String,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            modifier = Modifier.fillMaxWidth().semantics { paneTitle = title },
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
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                content()
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
internal fun AccountConfirmationDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    busy: Boolean = false
) {
    AccountActionDialog(title, onDismiss, busy) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
        MarinerSecondaryButton(
            text = confirm,
            onClick = onConfirm,
            enabled = !busy,
            destructive = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
