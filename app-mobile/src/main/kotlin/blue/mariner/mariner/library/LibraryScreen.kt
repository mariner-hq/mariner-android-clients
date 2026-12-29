package blue.mariner.mariner.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.home.HomeViewModel
import blue.mariner.mariner.home.homeItemKeys

/** Route for the Library hub, sharing Home's one in-memory feed load. */
@Composable
fun LibraryRoute(
    viewModel: HomeViewModel = hiltViewModel(),
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenCollections: () -> Unit = {},
    onOpenSmartPlaylists: () -> Unit = {},
    onOpenGenres: () -> Unit = {},
    onOpenPeople: () -> Unit = {},
    onOpenParties: () -> Unit = {},
    reselectToken: Long = 0L
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LibraryScreen(
        state = state,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onOpenLibrary = onOpenLibrary,
        onOpenFavorites = onOpenFavorites,
        onOpenCollections = onOpenCollections,
        onOpenSmartPlaylists = onOpenSmartPlaylists,
        onOpenGenres = onOpenGenres,
        onOpenPeople = onOpenPeople,
        onOpenParties = onOpenParties,
        reselectToken = reselectToken
    )
}

/** Library hub: artwork-first server libraries plus every discovery destination. */
@Composable
fun LibraryScreen(
    state: HomeUiState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLibrary: (HomeLibraryUi) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenSmartPlaylists: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenPeople: () -> Unit,
    onOpenParties: () -> Unit,
    modifier: Modifier = Modifier,
    reselectToken: Long = 0L
) {
    val gridState = rememberLazyGridState()
    var handledReselect by rememberSaveable { mutableLongStateOf(reselectToken) }
    LaunchedEffect(reselectToken) {
        if (reselectToken != handledReselect) {
            handledReselect = reselectToken
            gridState.scrollToItem(0)
        }
    }
    val refreshEnabled = libraryRefreshEnabled(state.state)
    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .background(MarinerPalette.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fontScale = LocalDensity.current.fontScale
            val horizontalPadding = LibraryLayoutMetrics.horizontalPadding(maxWidth)
            val gap = LibraryLayoutMetrics.gridGap(maxWidth)
            val columns = LibraryLayoutMetrics.libraryColumns(
                viewportWidth = maxWidth,
                horizontalPadding = horizontalPadding,
                fontScale = fontScale
            )
            val contentWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
            val discoverColumns = LibraryLayoutMetrics.discoverColumns(
                contentWidth = contentWidth,
                gap = gap,
                fontScale = fontScale
            )
            Column(modifier = Modifier.fillMaxSize()) {
                LibraryHeader(
                    refreshEnabled = refreshEnabled,
                    onRefresh = onRefresh,
                    horizontalPadding = horizontalPadding
                )
                val loaded = state.state as? HomeState.Loaded
                if (loaded != null && (loaded.isRefreshing || loaded.refreshError != null)) {
                    LibraryRefreshFeedback(
                        isRefreshing = loaded.isRefreshing,
                        refreshError = loaded.refreshError,
                        onRefresh = onRefresh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = horizontalPadding,
                                end = horizontalPadding,
                                top = MarinerSpacing.xs,
                                bottom = MarinerSpacing.xs
                            )
                    )
                }
                LibraryGrid(
                    state = state,
                    gridState = gridState,
                    columns = columns,
                    discoverColumns = discoverColumns,
                    gap = gap,
                    horizontalPadding = horizontalPadding,
                    onRetry = onRetry,
                    onRefresh = onRefresh,
                    onOpenLibrary = onOpenLibrary,
                    onOpenFavorites = onOpenFavorites,
                    onOpenCollections = onOpenCollections,
                    onOpenSmartPlaylists = onOpenSmartPlaylists,
                    onOpenGenres = onOpenGenres,
                    onOpenPeople = onOpenPeople,
                    onOpenParties = onOpenParties,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

private fun libraryRefreshEnabled(state: HomeState): Boolean = when (state) {
    HomeState.Loading -> false
    is HomeState.Error -> true
    is HomeState.Loaded -> !state.isRefreshing
}

@Composable
private fun LibraryHeader(refreshEnabled: Boolean, onRefresh: () -> Unit, horizontalPadding: Dp) {
    val refreshDescription = stringResource(R.string.home_refreshDescription)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = MarinerSpacing.xs,
                bottom = MarinerSpacing.xs
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.xxl),
            contentDescription = null
        )
        Text(
            text = stringResource(R.string.navigation_library),
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            modifier = Modifier
                .weight(1f)
                .padding(start = MarinerSpacing.xs)
                .semantics { heading() }
        )
        TextButton(
            onClick = onRefresh,
            enabled = refreshEnabled,
            modifier = Modifier
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .semantics { contentDescription = refreshDescription },
            colors = ButtonDefaults.textButtonColors(
                contentColor = MarinerPalette.PortLight,
                disabledContentColor = MarinerPalette.TextMuted
            )
        ) {
            Text(
                text = stringResource(R.string.home_refresh),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun LibraryGrid(
    state: HomeUiState,
    gridState: LazyGridState,
    columns: Int,
    discoverColumns: Int,
    gap: Dp,
    horizontalPadding: Dp,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLibrary: (HomeLibraryUi) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenSmartPlaylists: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenPeople: () -> Unit,
    onOpenParties: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = modifier.testTag("library-hub"),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = MarinerSpacing.sm,
            bottom = MarinerSpacing.xxl
        ),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        when (val content = state.state) {
            HomeState.Loading -> item(
                key = "libraries-loading",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                LibraryLoading()
            }
            is HomeState.Error -> item(
                key = "libraries-error",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                MarinerMessage(
                    title = stringResource(R.string.home_couldNotLoad),
                    message = content.message,
                    actionText = stringResource(R.string.common_tryAgain),
                    onAction = onRetry
                )
            }
            is HomeState.Loaded -> {
                if (content.content.libraries.isEmpty()) {
                    item(
                        key = "libraries-empty",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        MarinerMessage(
                            title = stringResource(R.string.navigation_libraryEmptyTitle),
                            message = stringResource(R.string.navigation_libraryEmptyMessage),
                            actionText = stringResource(R.string.home_refresh),
                            onAction = onRefresh
                        )
                    }
                } else {
                    libraryCoverItems(
                        content = content.content,
                        onOpenLibrary = onOpenLibrary
                    )
                }
            }
        }
        item(key = "discover-heading", span = { GridItemSpan(maxLineSpan) }) {
            LibrarySectionHeading(text = stringResource(R.string.home_discover))
        }
        item(key = "discover-entries", span = { GridItemSpan(maxLineSpan) }) {
            LibraryDiscoverGrid(
                columns = discoverColumns,
                gap = gap,
                onOpenFavorites = onOpenFavorites,
                onOpenCollections = onOpenCollections,
                onOpenSmartPlaylists = onOpenSmartPlaylists,
                onOpenGenres = onOpenGenres,
                onOpenPeople = onOpenPeople,
                onOpenParties = onOpenParties
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.libraryCoverItems(
    content: HomeContent,
    onOpenLibrary: (HomeLibraryUi) -> Unit
) {
    val libraryKeys = homeItemKeys("library", content.libraries.map { it.id })
    itemsIndexed(
        items = content.libraries,
        key = { index, _ -> libraryKeys[index] }
    ) { _, library ->
        LibraryCoverCard(
            library = library,
            onClick = { onOpenLibrary(library) }
        )
    }
}

@Composable
private fun LibraryRefreshFeedback(
    isRefreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val loadingDescription = stringResource(R.string.home_loadingAccessibility)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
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

@Composable
private fun LibraryLoading() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.home_loadingAccessibility))
        Text(
            text = stringResource(R.string.home_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}
