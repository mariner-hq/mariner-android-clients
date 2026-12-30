package blue.mariner.mariner.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.navigation.LocalTvBleedInsets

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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.observePlaybackChanges()
        }
    }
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
    val loaded = (state.state as? TvHomeState.Loaded)?.content
    val insets = LocalTvBleedInsets.current
    val feedVisible = loaded != null && !loaded.isEmpty
    val frame = when {
        insets == null -> Modifier.safeDrawingPadding()
        feedVisible -> Modifier
        else -> Modifier.padding(insets)
    }
    Column(
        modifier = modifier.fillMaxSize().background(MarinerPalette.Background).then(frame)
    ) {
        if (loaded?.spotlight == null && state.displayName.isNotBlank()) {
            val identityFrame = if (feedVisible && insets != null) {
                val direction = LocalLayoutDirection.current
                Modifier.padding(
                    start = insets.calculateStartPadding(direction),
                    end = insets.calculateEndPadding(direction),
                    top = insets.calculateTopPadding()
                )
            } else {
                Modifier
            }
            TvHomeIdentity(
                displayName = state.displayName,
                style = MaterialTheme.typography.bodyMedium,
                iconSize = MarinerSpacing.xl,
                contentColor = MarinerPalette.OnSurfaceVariant,
                iconTint = MarinerPalette.OnSurfaceVariant,
                modifier = identityFrame.padding(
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
            val hasLibraries = state.content.hasLibraries
            TvEmptyState(
                title = stringResource(
                    if (hasLibraries) {
                        R.string.tvHome_noHighlightsTitle
                    } else {
                        R.string.tvHome_emptyTitle
                    }
                ),
                message = stringResource(
                    if (hasLibraries) {
                        R.string.tvHome_noHighlightsMessage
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
        val layoutDirection = LocalLayoutDirection.current
        val insets = LocalTvBleedInsets.current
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
        val canvasInsets = TvHomeCanvasInsets(
            bleed = insets != null,
            contentStart = insets?.calculateStartPadding(layoutDirection) ?: 0.dp,
            contentEnd = insets?.calculateEndPadding(layoutDirection) ?: 0.dp,
            top = if (state.content.spotlight == null && displayName.isNotBlank()) {
                0.dp
            } else {
                insets?.calculateTopPadding() ?: 0.dp
            },
            bottom = insets?.calculateBottomPadding() ?: 0.dp
        )
        TvHomeFeed(
            state = state,
            displayName = displayName,
            focusTracker = focusTracker,
            metrics = metrics,
            canvasInsets = canvasInsets,
            viewportWidth = maxWidth,
            viewportHeight = maxHeight,
            lowerShelfSpacingPx = lowerShelfSpacingPx,
            onRefresh = onRefresh,
            onOpenItem = onOpenItem,
            onOpenShow = onOpenShow,
            onPlay = onPlay
        )
    }
}
