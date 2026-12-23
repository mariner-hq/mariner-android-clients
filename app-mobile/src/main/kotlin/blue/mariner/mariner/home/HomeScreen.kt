package blue.mariner.mariner.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

@Composable
fun HomeRoute(
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {},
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
    onDismissMaintenanceNotice: () -> Unit = {}
) {
    var showMore by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .fillMaxHeight()
        ) {
            HomeMasthead(
                onSearch = onSearch,
                onOpenAccount = onOpenAccount,
                onOpenMore = { showMore = true }
            )
            when (val contentState = state.state) {
                HomeState.Loading -> HomeLoading(
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is HomeState.Error -> HomeError(
                    message = contentState.message,
                    onRetry = onRetry,
                    onOpenDownloads = onOpenDownloads,
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is HomeState.Loaded -> HomeLoaded(
                    state = contentState,
                    onRefresh = onRefresh,
                    onOpenLibrary = onOpenLibrary,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow,
                    partySpotlight = state.partySpotlight,
                    onOpenParty = onOpenParty,
                    partyInvite = state.partyInvite,
                    partyInviteBusy = state.partyInviteBusy,
                    partyInviteError = state.partyInviteError,
                    onStartParty = onStartParty,
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
        if (showMore) {
            val refreshEnabled = when (val contentState = state.state) {
                HomeState.Loading -> false
                is HomeState.Error -> true
                is HomeState.Loaded -> !contentState.isRefreshing
            }
            HomeMoreSheet(
                displayName = state.displayName,
                refreshEnabled = refreshEnabled,
                onDismiss = { showMore = false },
                onOpenDownloads = onOpenDownloads,
                onOpenFavorites = onOpenFavorites,
                onOpenCollections = onOpenCollections,
                onOpenSmartPlaylists = onOpenSmartPlaylists,
                onOpenGenres = onOpenGenres,
                onOpenPeople = onOpenPeople,
                onOpenParties = onOpenParties,
                onRefresh = onRefresh
            )
        }
    }
}

@Composable
private fun HomeMasthead(
    onSearch: () -> Unit,
    onOpenAccount: (() -> Unit)?,
    onOpenMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = MarinerSpacing.lg,
                end = MarinerSpacing.sm,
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
            text = stringResource(R.string.home_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            modifier = Modifier
                .weight(1f)
                .padding(start = MarinerSpacing.xs)
                .semantics { heading() }
        )
        MarinerIconButton(
            icon = MarinerIcon.Search,
            contentDescription = stringResource(R.string.home_search),
            onClick = onSearch
        )
        onOpenAccount?.let { openAccount ->
            MarinerIconButton(
                icon = MarinerIcon.Account,
                contentDescription = stringResource(R.string.home_openAccount),
                onClick = openAccount
            )
        }
        MarinerIconButton(
            icon = MarinerIcon.More,
            contentDescription = stringResource(R.string.home_more),
            onClick = onOpenMore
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
        }
    }
}
