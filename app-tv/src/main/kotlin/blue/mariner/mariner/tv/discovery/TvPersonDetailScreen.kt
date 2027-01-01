package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerHeadshotAvatar
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.account.TvAvatarCatalog
import blue.mariner.mariner.tv.browse.EntriesContent
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvTopBar
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import blue.mariner.mariner.tv.navigation.discoveryFocusGroup

/** Only the signed-in navigation host can open a person. */
internal val LocalTvOpenPerson = compositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun TvPersonDetailRoute(
    personId: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: TvPersonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(personId) { viewModel.load(personId) }
    TvPersonDetailScreen(
        state,
        onBack,
        onOpenItem,
        onOpenShow,
        viewModel::retry,
        viewModel::loadMore
    )
}

@Composable
internal fun TvPersonDetailScreen(
    state: TvPersonDetailState,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit
) {
    val navigation = LocalTvNavigationFocusScope.current
    val back = remember { FocusRequester() }
    val person = (state as? TvPersonDetailState.Loaded)?.person
    val credits = when (state) {
        is TvPersonDetailState.Loaded -> state.credits
        is TvPersonDetailState.Error -> TvEntriesState.Error(state.message)
        TvPersonDetailState.Loading -> TvEntriesState.Loading
    }
    Column(Modifier.fillMaxSize().discoveryFocusGroup(navigation)) {
        TvTopBar(
            title = person?.name ?: stringResource(R.string.tvSearch_people),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = back
        ) {
            if (person != null) {
                person.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                MarinerHeadshotAvatar(
                    initials = TvAvatarCatalog.initialsFor(person.name),
                    headshotPath = person.headshotPath,
                    modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                )
            }
        }
        when (credits) {
            TvEntriesState.Loading, TvEntriesState.None -> {
                LaunchedEffect(Unit) {
                    if (navigation?.railOwnsDeliberateFocus != true) back.requestFocus()
                }
                TvLoadingState(stringResource(R.string.tvDetail_loading), Modifier.fillMaxSize())
            }
            is TvEntriesState.Error -> TvErrorState(
                stringResource(R.string.tvDetail_couldNotLoad),
                credits.message,
                onRetry,
                Modifier.fillMaxSize()
            )
            is TvEntriesState.Loaded -> if (credits.entries.isEmpty()) {
                TvEmptyState(
                    title = stringResource(R.string.tvSearch_noResultsTitle),
                    message = credits.loadMoreError ?: stringResource(R.string.tvSearch_noCredits),
                    modifier = Modifier.fillMaxSize(),
                    actionText = stringResource(
                        if (credits.hasMore) R.string.tvCommon_loadMore else R.string.tvCommon_back
                    ),
                    onAction = if (credits.hasMore) onLoadMore else onBack
                )
            } else {
                EntriesContent(
                    state = credits,
                    onRetry = onRetry,
                    onRefresh = onRetry,
                    onLoadMore = onLoadMore,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}
