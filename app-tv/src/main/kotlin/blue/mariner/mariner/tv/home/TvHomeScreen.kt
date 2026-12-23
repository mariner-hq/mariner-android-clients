package blue.mariner.mariner.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner

@Stable
internal class TvHomeFocusTracker {
    var outsideSource by mutableStateOf<String?>(null)
        private set

    fun update(source: String, isFocused: Boolean) {
        if (isFocused) {
            outsideSource = source
        } else if (outsideSource == source) {
            outsideSource = null
        }
    }

    fun clearOutsideFocus() {
        outsideSource = null
    }
}

internal const val REFRESH_FOCUS_SOURCE = "refresh"

internal fun Modifier.trackHomeFocus(tracker: TvHomeFocusTracker, source: String): Modifier =
    onFocusChanged { focusState -> tracker.update(source, focusState.isFocused) }

@Composable
fun TvHomeRoute(
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit = { _, _ -> },
    viewModel: TvHomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TvHomeScreen(
        state = state,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onPlay = onPlay
    )
}

@Composable
fun TvHomeScreen(
    state: TvHomeUiState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPlay: (String, String) -> Unit = { _, _ -> }
) {
    val focusTracker = remember { TvHomeFocusTracker() }
    val loadedSpotlight = (state.state as? TvHomeState.Loaded)?.content?.spotlight
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
    ) {
        if (loadedSpotlight == null && state.displayName.isNotBlank()) {
            Text(
                text = stringResource(R.string.tvShell_signedInAs, state.displayName),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = MarinerSpacing.lg,
                    vertical = MarinerSpacing.md
                )
            )
        }
        when (val contentState = state.state) {
            TvHomeState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvHome_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvHomeState.Error -> TvErrorState(
                title = stringResource(R.string.tvHome_couldNotLoad),
                message = contentState.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvHomeState.Loaded -> TvHomeLoaded(
                state = contentState,
                displayName = state.displayName,
                focusTracker = focusTracker,
                onRefresh = onRefresh,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onPlay = onPlay,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun TvHomeLoaded(
    state: TvHomeState.Loaded,
    displayName: String,
    focusTracker: TvHomeFocusTracker,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.content.isEmpty) {
        Column(
            modifier = modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            state.refreshError?.let { message ->
                TvNoticeBanner(
                    message = message,
                    accent = MarinerPalette.Error,
                    modifier = Modifier.padding(bottom = MarinerSpacing.md)
                )
            }
            TvEmptyState(
                title = stringResource(R.string.tvHome_emptyTitle),
                message = stringResource(
                    if (state.content.hasLibraries) {
                        R.string.tvHome_emptyNoItems
                    } else {
                        R.string.tvHome_emptyMessage
                    }
                ),
                actionText = stringResource(R.string.tvCommon_refresh),
                onAction = onRefresh
            )
        }
        return
    }
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val fontScale = density.fontScale
        val metrics = remember(maxHeight, fontScale) {
            TvHomeLayoutMetrics.resolve(viewportHeight = maxHeight, fontScale = fontScale)
        }
        val lowerShelfSpacingPx = remember(metrics, constraints.maxHeight, density) {
            tvHomeLowerShelfSpacingPx(
                preferredSpacingPx = with(density) { metrics.spacing.shelfSpacing.toPx() },
                containerSizePx = constraints.maxHeight.toFloat()
            )
        }
        TvHomeFeed(
            state = state,
            displayName = displayName,
            focusTracker = focusTracker,
            metrics = metrics,
            viewportHeight = maxHeight,
            lowerShelfSpacingPx = lowerShelfSpacingPx,
            onRefresh = onRefresh,
            onOpenItem = onOpenItem,
            onOpenShow = onOpenShow,
            onPlay = onPlay
        )
    }
}
