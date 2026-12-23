package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun HomeFeedback(
    isRefreshing: Boolean,
    refreshError: String?,
    maintenanceNotice: String?,
    onDismissMaintenanceNotice: () -> Unit,
    onRefresh: () -> Unit,
    maxHeight: Dp,
    modifier: Modifier = Modifier
) {
    val loadingDescription = stringResource(R.string.home_loadingAccessibility)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .background(MarinerPalette.Background)
            .verticalScroll(rememberScrollState())
            .padding(
                start = MarinerSpacing.lg,
                end = MarinerSpacing.lg,
                top = MarinerSpacing.sm
            ),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        maintenanceNotice?.let { notice ->
            MaintenanceNotice(
                message = notice,
                onDismiss = onDismissMaintenanceNotice
            )
        }
        if (isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .semantics {
                        contentDescription = loadingDescription
                        liveRegion = LiveRegionMode.Polite
                    },
                color = MarinerPalette.PortLight,
                trackColor = MarinerPalette.SurfaceContainerHigh
            )
        }
        refreshError?.let { message ->
            MarinerInlineError(
                message = message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRefresh
            )
        }
    }
}
