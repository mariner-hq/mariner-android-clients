package blue.mariner.mariner.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
fun HomeRoute(
    onSignOut: () -> Unit,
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
        onSignOut = onSignOut,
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
    onSignOut: () -> Unit,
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        HomeHeader(
            displayName = state.displayName,
            onSignOut = onSignOut,
            onSearch = onSearch,
            onOpenDownloads = onOpenDownloads,
            onOpenParties = onOpenParties,
            onOpenFavorites = onOpenFavorites,
            onOpenCollections = onOpenCollections,
            onOpenSmartPlaylists = onOpenSmartPlaylists,
            onOpenGenres = onOpenGenres,
            onOpenPeople = onOpenPeople,
            onOpenAccount = onOpenAccount,
            maintenanceNotice = maintenanceNotice,
            onDismissMaintenanceNotice = onDismissMaintenanceNotice
        )
        when (val contentState = state.state) {
            HomeState.Loading -> HomeLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is HomeState.Error -> HomeError(
                message = contentState.message,
                onRetry = onRetry,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeHeader(
    displayName: String,
    onSignOut: () -> Unit,
    onSearch: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenParties: () -> Unit,
    onOpenFavorites: (() -> Unit)?,
    onOpenCollections: (() -> Unit)?,
    onOpenSmartPlaylists: (() -> Unit)?,
    onOpenGenres: (() -> Unit)?,
    onOpenPeople: (() -> Unit)?,
    onOpenAccount: (() -> Unit)?,
    maintenanceNotice: String?,
    onDismissMaintenanceNotice: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.home_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                if (displayName.isNotBlank()) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
            MarinerSecondaryButton(
                text = stringResource(R.string.common_signOut),
                onClick = onSignOut
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(
                space = MarinerSpacing.sm,
                alignment = Alignment.End
            ),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerSecondaryButton(
                text = stringResource(R.string.home_search),
                onClick = onSearch
            )
            val downloadsDescription = stringResource(R.string.home_downloadsDescription)
            MarinerSecondaryButton(
                text = stringResource(R.string.home_downloads),
                onClick = onOpenDownloads,
                modifier = Modifier.semantics {
                    contentDescription = downloadsDescription
                }
            )
            onOpenAccount?.let { openAccount ->
                val accountDescription = stringResource(R.string.home_openAccount)
                MarinerSecondaryButton(
                    text = stringResource(R.string.account_title),
                    onClick = openAccount,
                    modifier = Modifier.semantics {
                        contentDescription = accountDescription
                    }
                )
            }
        }
        val discoveryEntries = listOfNotNull(
            onOpenFavorites?.let { action ->
                DiscoveryEntryButton(
                    label = stringResource(R.string.favorites_title),
                    description = stringResource(R.string.home_openFavorites),
                    onClick = action
                )
            },
            onOpenCollections?.let { action ->
                DiscoveryEntryButton(
                    label = stringResource(R.string.collections_title),
                    description = stringResource(R.string.home_openCollections),
                    onClick = action
                )
            },
            onOpenSmartPlaylists?.let { action ->
                DiscoveryEntryButton(
                    label = stringResource(R.string.smartPlaylists_title),
                    description = stringResource(R.string.home_openSmartPlaylists),
                    onClick = action
                )
            },
            onOpenGenres?.let { action ->
                DiscoveryEntryButton(
                    label = stringResource(R.string.genres_title),
                    description = stringResource(R.string.home_openGenres),
                    onClick = action
                )
            },
            onOpenPeople?.let { action ->
                DiscoveryEntryButton(
                    label = stringResource(R.string.people_title),
                    description = stringResource(R.string.home_openPeople),
                    onClick = action
                )
            }
        )
        if (discoveryEntries.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                discoveryEntries.forEach { entry ->
                    val label = entry.label
                    val description = entry.description
                    val action = entry.onClick
                    MarinerSecondaryButton(
                        text = label,
                        onClick = action,
                        modifier = Modifier.semantics {
                            contentDescription = description
                        }
                    )
                }
            }
        }
        val partiesDescription = stringResource(R.string.party_openParties)
        MarinerSecondaryButton(
            text = stringResource(R.string.party_watchTogether),
            onClick = onOpenParties,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = partiesDescription }
        )
        if (maintenanceNotice != null) {
            Text(
                text = maintenanceNotice,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.Error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.common_dismiss),
                onClick = onDismissMaintenanceNotice
            )
        }
    }
}

private data class DiscoveryEntryButton(
    val label: String,
    val description: String,
    val onClick: () -> Unit
)

@Composable
private fun HomeLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.home_loadingAccessibility))
        Text(
            text = stringResource(R.string.home_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HomeError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.home_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}
