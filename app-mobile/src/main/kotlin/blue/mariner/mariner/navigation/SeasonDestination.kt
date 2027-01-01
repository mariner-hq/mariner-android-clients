package blue.mariner.mariner.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import blue.mariner.mariner.discovery.SeasonDetailRoute
import blue.mariner.mariner.discovery.SeasonDetailViewModel

@Composable
internal fun DiscoveryNavigationViewModel.SeasonDestination(
    state: DiscoveryNavigationState,
    destination: DiscoveryDestination.SeasonDetail,
    season: SeasonDetailViewModel = hiltViewModel()
) {
    SeasonDetailRoute(
        onOpenPerson = ::openCredit,
        seasonId = destination.seasonId,
        onBack = { back() },
        onOpenEpisode = { navigate(DiscoveryDestination.ItemDetail(it)) },
        viewModel = season
    )
    LaunchedEffect(season, state) {
        season.refreshProgress(takePlayedEpisodes(state))
    }
}
