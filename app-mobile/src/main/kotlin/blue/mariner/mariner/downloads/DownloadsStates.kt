package blue.mariner.mariner.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightHorizon

@Composable
internal fun DownloadsLoading(modifier: Modifier = Modifier) {
    DownloadsStateHost(modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            MarinerLoading(
                contentDescription = stringResource(
                    R.string.downloads_loadingAccessibility
                )
            )
            Text(
                text = stringResource(R.string.downloads_loading),
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun DownloadsError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    DownloadsStateHost(modifier = modifier) {
        DownloadsStatePanel(
            title = stringResource(R.string.downloads_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry,
            testTag = "downloads-error-state"
        )
    }
}

@Composable
internal fun DownloadsEmpty(
    state: DownloadsUiState,
    onRefresh: () -> Unit,
    onDismissActionError: () -> Unit,
    modifier: Modifier = Modifier
) {
    DownloadsStateHost(modifier = modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = MarinerSpacing.minTouchTarget * 10f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            if (state.isRefreshing) {
                RefreshingBar()
            }
            state.refreshError?.let { message ->
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
            state.actionError?.let { message ->
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_dismiss),
                    onRetry = onDismissActionError
                )
            }
            DownloadsStatePanel(
                title = stringResource(R.string.downloads_emptyTitle),
                message = stringResource(R.string.downloads_emptyMessage),
                testTag = "downloads-empty-state"
            )
        }
    }
}

@Composable
internal fun DownloadsPendingDeletion(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    DownloadsStateHost(modifier = modifier) {
        DownloadsStatePanel(
            title = stringResource(R.string.downloads_pendingDeletionTitle),
            message = stringResource(R.string.downloads_pendingDeletionMessage),
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry,
            testTag = "downloads-pending-deletion-state"
        )
    }
}

@Composable
private fun DownloadsStateHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = modifier) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
                .padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            content()
        }
    }
}

@Composable
private fun DownloadsStatePanel(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    testTag: String
) {
    Column(
        modifier = modifier
            .widthIn(max = MarinerSpacing.minTouchTarget * 10f)
            .fillMaxWidth()
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(MarinerSpacing.minTouchTarget * 2.75f)
                .clip(RoundedCornerShape(MarinerRadius.large)),
            contentAlignment = Alignment.Center
        ) {
            PortLightHorizon(
                modifier = Modifier.fillMaxWidth(),
                markSize = MarinerSpacing.minTouchTarget
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
        )
        if (actionText != null && onAction != null) {
            DownloadActionButton(
                text = actionText,
                icon = MarinerIcon.Retry,
                onClick = onAction,
                tone = DownloadActionTone.Primary,
                modifier = Modifier.padding(top = MarinerSpacing.xs)
            )
        }
    }
}

@Composable
internal fun RefreshingBar() {
    val description = stringResource(R.string.downloads_loadingAccessibility)
    LinearProgressIndicator(
        modifier = Modifier
            .fillMaxWidth()
            .height(MarinerSpacing.xs)
            .semantics {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            },
        color = MarinerPalette.PortLightForeground,
        trackColor = MarinerPalette.SurfaceContainerHigh
    )
}

@Composable
internal fun DownloadsDeleteDialog(
    pending: DownloadDeleteConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val confirmLabel = stringResource(R.string.downloads_deleteConfirm)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MarinerPalette.SurfaceContainerHigh,
        titleContentColor = MarinerPalette.OnSurface,
        textContentColor = MarinerPalette.OnSurfaceVariant,
        title = {
            Text(
                text = stringResource(R.string.downloads_deleteTitle),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Box(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(
                        if (pending.isOriginal) {
                            R.string.downloads_deleteOriginalMessage
                        } else {
                            R.string.downloads_deleteMessage
                        },
                        pending.title
                    ),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .semantics { contentDescription = confirmLabel },
                colors = ButtonDefaults.textButtonColors(contentColor = MarinerPalette.Error)
            ) {
                Text(
                    text = confirmLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MarinerPalette.PortLightForeground
                )
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    )
}
