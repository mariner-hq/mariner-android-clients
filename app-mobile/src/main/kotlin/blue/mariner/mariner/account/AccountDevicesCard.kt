package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField

/** Owns device list states, rename/merge/revoke actions and destructive dialogs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountDevicesCard(
    state: AccountUiState,
    onRetry: () -> Unit,
    onRename: (String, String?) -> Unit,
    onMerge: (String, String) -> Unit,
    onRevoke: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var renameTarget by remember { mutableStateOf<AccountDeviceUi?>(null) }
    var renameName by remember { mutableStateOf("") }
    var mergeSource by remember { mutableStateOf<AccountDeviceUi?>(null) }
    var mergeTarget by remember { mutableStateOf<AccountDeviceUi?>(null) }
    var revokeTarget by remember { mutableStateOf<AccountDeviceUi?>(null) }

    LaunchedEffect(state.devices) {
        val ids = state.devices.map { it.id }.toSet()
        if (renameTarget != null && renameTarget?.id !in ids) renameTarget = null
        if (mergeSource != null && mergeSource?.id !in ids) {
            mergeSource = null
            mergeTarget = null
        }
        if (revokeTarget != null && revokeTarget?.id !in ids) revokeTarget = null
    }

    AccountSectionCard(
        title = stringResource(R.string.account_devicesTitle),
        modifier = modifier
    ) {
        val error = state.devicesError ?: state.devicesActionError
        if (!state.devicesLoaded && state.devices.isEmpty()) {
            if (state.devicesLoading || error == null) {
                val loading = stringResource(R.string.common_loading)
                AccountLoadingRow(text = loading, description = loading)
            } else {
                InlineRetry(error = error, onRetry = onRetry)
            }
            return@AccountSectionCard
        }
        if (state.devices.isEmpty()) {
            Text(
                text = stringResource(R.string.account_devicesEmpty),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        } else {
            state.devices.forEach { device ->
                val isBusy = device.id in state.busyDeviceIds
                val others = state.devices.filter { it.id != device.id }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.TextFoam
                    )
                    device.platformBrowserLabel?.let { metadata ->
                        Text(
                            text = metadata,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.TextMuted
                        )
                    }
                    Text(
                        text = listOf(device.lastActiveLabel, device.activeSessionsLabel)
                            .joinToString(stringResource(R.string.common_listSeparator)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    if (isBusy) {
                        Text(
                            text = stringResource(R.string.account_deviceBusy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.PortLight,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                    ) {
                        val renameDescription = stringResource(
                            R.string.account_renameDeviceDescription,
                            device.displayName
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.account_renameDevice),
                            onClick = {
                                renameName = device.name ?: device.displayName
                                renameTarget = device
                            },
                            enabled = !isBusy,
                            modifier = Modifier.semantics {
                                contentDescription = renameDescription
                            }
                        )
                        if (others.isNotEmpty()) {
                            val mergeDescription = stringResource(
                                R.string.account_mergeDeviceDescription,
                                device.displayName
                            )
                            MarinerSecondaryButton(
                                text = stringResource(R.string.account_mergeDevice),
                                onClick = {
                                    mergeSource = device
                                    mergeTarget = null
                                },
                                enabled = !isBusy,
                                modifier = Modifier.semantics {
                                    contentDescription = mergeDescription
                                }
                            )
                        }
                        val revokeDescription = stringResource(
                            R.string.account_revokeDeviceDescription,
                            device.displayName
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.account_revokeDevice),
                            onClick = { revokeTarget = device },
                            enabled = !isBusy,
                            destructive = true,
                            modifier = Modifier.semantics {
                                contentDescription = revokeDescription
                            }
                        )
                    }
                }
            }
        }
        if (error != null && state.devicesLoaded) {
            InlineRetry(error = error, onRetry = onRetry)
        }
    }

    renameTarget?.let { target ->
        val busy = target.id in state.busyDeviceIds
        AlertDialog(
            onDismissRequest = { if (!busy) renameTarget = null },
            title = { Text(text = stringResource(R.string.account_renameDeviceTitle)) },
            text = {
                MarinerTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = stringResource(R.string.account_deviceNameLabel),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                MarinerPrimaryButton(
                    text = stringResource(R.string.common_save),
                    onClick = {
                        val trimmed = renameName.trim()
                        renameTarget = null
                        onRename(target.id, trimmed.takeIf(String::isNotEmpty))
                    },
                    enabled = !busy
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { renameTarget = null },
                    enabled = !busy
                )
            }
        )
    }

    mergeSource?.let { source ->
        val target = mergeTarget
        if (target == null) {
            val others = state.devices.filter {
                it.id != source.id && it.id !in state.busyDeviceIds
            }
            AlertDialog(
                onDismissRequest = { mergeSource = null },
                title = { Text(text = stringResource(R.string.account_mergeChooseTitle)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
                        Text(
                            text = stringResource(
                                R.string.account_mergeChooseMessage,
                                source.displayName
                            )
                        )
                        others.forEach { candidate ->
                            MarinerSecondaryButton(
                                text = candidate.displayName,
                                onClick = { mergeTarget = candidate }
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.common_cancel),
                        onClick = { mergeSource = null }
                    )
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { mergeTarget = null },
                title = { Text(text = stringResource(R.string.account_mergeConfirmTitle)) },
                text = {
                    Text(
                        text = stringResource(
                            R.string.account_mergeConfirmMessage,
                            source.displayName,
                            target.displayName
                        )
                    )
                },
                confirmButton = {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.account_mergeConfirm),
                        onClick = {
                            mergeSource = null
                            mergeTarget = null
                            onMerge(source.id, target.id)
                        },
                        destructive = true
                    )
                },
                dismissButton = {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.common_cancel),
                        onClick = { mergeTarget = null }
                    )
                }
            )
        }
    }

    revokeTarget?.let { target ->
        val busy = target.id in state.busyDeviceIds
        AlertDialog(
            onDismissRequest = { if (!busy) revokeTarget = null },
            title = { Text(text = stringResource(R.string.account_revokeDeviceTitle)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.account_revokeDeviceMessage,
                        target.displayName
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
private fun InlineRetry(error: String, onRetry: () -> Unit) {
    MarinerInlineError(
        message = error,
        retryText = stringResource(R.string.common_tryAgain),
        onRetry = onRetry
    )
}
