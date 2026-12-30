package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
fun HomeRoute(
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {},
    onPlay: (String, String) -> Unit = { _, _ -> },
    onSearch: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenParties: () -> Unit = {},
    onOpenParty: (String) -> Unit = {},
    onOpenFavorites: (() -> Unit)? = null,
    onOpenCollections: (() -> Unit)? = null,
    onOpenSmartPlaylists: (() -> Unit)? = null,
    onOpenGenres: (() -> Unit)? = null,
    onOpenPeople: (() -> Unit)? = null,
    onOpenAccount: (() -> Unit)? = null,
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    reselectToken: Long = 0L,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.openPartyId) {
        val partyId = state.openPartyId ?: return@LaunchedEffect
        viewModel.consumeOpenParty()
        onOpenParty(partyId)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onVisible()
        viewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHidden()
        }
    }
    HomeScreen(
        state = state,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onOpenLibrary = onOpenLibrary,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onPlay = onPlay,
        onSearch = onSearch,
        onOpenDownloads = onOpenDownloads,
        onOpenParties = onOpenParties,
        onOpenParty = onOpenParty,
        onOpenFavorites = onOpenFavorites,
        onOpenCollections = onOpenCollections,
        onOpenSmartPlaylists = onOpenSmartPlaylists,
        onOpenGenres = onOpenGenres,
        onOpenPeople = onOpenPeople,
        onOpenAccount = onOpenAccount,
        maintenanceNotice = maintenanceNotice,
        onDismissMaintenanceNotice = onDismissMaintenanceNotice,
        reselectToken = reselectToken,
        onStartParty = viewModel::startParty
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onStartParty: () -> Unit = {},
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {},
    onPlay: (String, String) -> Unit = { _, _ -> },
    onSearch: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenParties: () -> Unit = {},
    onOpenParty: (String) -> Unit = {},
    onOpenFavorites: (() -> Unit)? = null,
    onOpenCollections: (() -> Unit)? = null,
    onOpenSmartPlaylists: (() -> Unit)? = null,
    onOpenGenres: (() -> Unit)? = null,
    onOpenPeople: (() -> Unit)? = null,
    onOpenAccount: (() -> Unit)? = null,
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    reselectToken: Long = 0L
) {
    val listState = rememberLazyListState()
    var handledReselect by rememberSaveable { mutableLongStateOf(reselectToken) }
    LaunchedEffect(reselectToken) {
        if (reselectToken != handledReselect) {
            handledReselect = reselectToken
            listState.scrollToItem(0)
        }
    }
    val refreshEnabled = when (val contentState = state.state) {
        HomeState.Loading -> false
        is HomeState.Error -> true
        is HomeState.Loaded -> !contentState.isRefreshing
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        when (val contentState = state.state) {
            HomeState.Loading -> BoundedStateScaffold {
                HomeMasthead(
                    refreshEnabled = refreshEnabled,
                    onRefresh = onRefresh
                )
                HomeLoading(
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
            is HomeState.Error -> BoundedStateScaffold {
                HomeMasthead(
                    refreshEnabled = refreshEnabled,
                    onRefresh = onRefresh
                )
                HomeError(
                    message = contentState.message,
                    offlineResumes = contentState.offlineResumes,
                    onPlay = onPlay,
                    onRetry = onRetry,
                    onOpenDownloads = onOpenDownloads,
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
            is HomeState.Loaded -> HomeLoaded(
                state = contentState,
                refreshEnabled = refreshEnabled,
                onRefresh = onRefresh,
                onOpenLibrary = onOpenLibrary,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onPlay = onPlay,
                partySpotlight = state.partySpotlight,
                onOpenParty = onOpenParty,
                partyInvite = state.partyInvite,
                partyInviteBusy = state.partyInviteBusy,
                partyInviteError = state.partyInviteError,
                onStartParty = onStartParty,
                maintenanceNotice = maintenanceNotice,
                onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                listState = listState,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BoundedStateScaffold(content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .fillMaxHeight(),
            content = content
        )
    }
}

@Composable
internal fun MaintenanceNotice(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dismissLabel = stringResource(R.string.common_dismiss)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(
                start = MarinerSpacing.md,
                end = MarinerSpacing.sm,
                top = MarinerSpacing.sm,
                bottom = MarinerSpacing.xs
            ),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.Error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                HomeTextAction(
                    text = dismissLabel,
                    onClick = onDismiss
                )
            }
        }
    }
}

@Composable
internal fun HomeTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true
) {
    val label = description
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .then(
                if (label != null) {
                    Modifier.semantics { contentDescription = label }
                } else {
                    Modifier
                }
            ),
        colors = ButtonDefaults.textButtonColors(
            contentColor = MarinerPalette.PortLight,
            disabledContentColor = MarinerPalette.TextMuted
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HomeLoading(
    maintenanceNotice: String?,
    onDismissMaintenanceNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            maintenanceNotice?.let { notice ->
                MaintenanceNotice(
                    message = notice,
                    onDismiss = onDismissMaintenanceNotice
                )
            }
            MarinerLoading(contentDescription = stringResource(R.string.home_loadingAccessibility))
            Text(
                text = stringResource(R.string.home_loading),
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun HomeError(
    message: String,
    offlineResumes: List<HomeCard>,
    onPlay: (String, String) -> Unit,
    onRetry: () -> Unit,
    onOpenDownloads: () -> Unit,
    maintenanceNotice: String?,
    onDismissMaintenanceNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            maintenanceNotice?.let { notice ->
                MaintenanceNotice(
                    message = notice,
                    onDismiss = onDismissMaintenanceNotice
                )
            }
            MarinerMessage(
                title = stringResource(R.string.home_couldNotLoad),
                message = message,
                actionText = stringResource(R.string.common_tryAgain),
                onAction = onRetry
            )
            HomeTextAction(
                text = stringResource(R.string.home_downloads),
                onClick = onOpenDownloads,
                description = stringResource(R.string.home_downloadsDescription)
            )
            if (offlineResumes.isNotEmpty()) {
                SectionTitle(stringResource(R.string.home_continueWatching))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                    items(offlineResumes, key = { it.id }) { card ->
                        HomeWideCard(
                            card = card,
                            width = HomeLayoutMetrics.wideRailCardWidth,
                            onOpenItem = { onPlay(card.id, card.title) },
                            onOpenShow = {},
                            onPlay = onPlay
                        )
                    }
                }
            }
        }
    }
}
