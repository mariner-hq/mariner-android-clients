package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun ItemDetailRoute(
    itemId: String,
    onBack: () -> Unit,
    onPlay: (String, String) -> Unit = { _, _ -> },
    onDownload: (String, String) -> Unit = { _, _ -> },
    onSubtitles: ((String, String) -> Unit)? = null,
    onOpenParty: (String) -> Unit = {},
    onAddToCollection: ((String, String) -> Unit)? = null,
    viewModel: ItemDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId) { viewModel.load(itemId) }
    LaunchedEffect(state.party.openPartyId) {
        state.party.openPartyId?.let { partyId ->
            viewModel.consumeOpenParty()
            onOpenParty(partyId)
        }
    }
    ItemDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onPlay = onPlay,
        onDownload = onDownload,
        onSubtitles = onSubtitles,
        onStartParty = { _, _ -> viewModel.startParty() },
        onJoinParty = { _, _ -> viewModel.openExistingParty() },
        onToggleFavorite = viewModel::toggleFavorite,
        onAddToCollection = onAddToCollection
    )
}

@Composable
fun ItemDetailScreen(
    state: ItemDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: ((String, String) -> Unit)? = null,
    onDownload: ((String, String) -> Unit)? = null,
    onSubtitles: ((String, String) -> Unit)? = null,
    onStartParty: ((String, String) -> Unit)? = null,
    onJoinParty: ((String, String) -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null,
    onAddToCollection: ((String, String) -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.detail_itemTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val contentState = state.state) {
            ItemDetailState.Loading -> DetailLoadingState(
                contentDescription = stringResource(R.string.detail_loadingAccessibility),
                message = stringResource(R.string.detail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is ItemDetailState.Error -> DetailErrorState(
                title = stringResource(R.string.detail_couldNotLoad),
                message = contentState.message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is ItemDetailState.Loaded -> ItemDetailLoaded(
                detail = contentState.detail,
                party = state.party,
                favorite = state.favorite,
                onPlay = onPlay,
                onDownload = onDownload,
                onSubtitles = onSubtitles,
                onStartParty = onStartParty,
                onJoinParty = onJoinParty,
                onToggleFavorite = onToggleFavorite,
                onAddToCollection = onAddToCollection,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun ItemDetailLoaded(
    detail: ItemDetailUi,
    party: ItemDetailPartyUi,
    favorite: ItemFavoriteUi,
    onPlay: ((String, String) -> Unit)?,
    onDownload: ((String, String) -> Unit)?,
    onSubtitles: ((String, String) -> Unit)?,
    onStartParty: ((String, String) -> Unit)?,
    onJoinParty: ((String, String) -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onAddToCollection: ((String, String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        item {
            DetailArtworkHero(
                hasArtwork = detail.hasArtwork,
                posterPath = detail.posterPath,
                backdropPath = detail.backdropPath
            )
        }
        item {
            DetailSectionTitle(title = detail.title)
        }
        if (
            (
                onPlay != null ||
                    onDownload != null ||
                    onSubtitles != null ||
                    onStartParty != null ||
                    onJoinParty != null ||
                    onToggleFavorite != null ||
                    onAddToCollection != null
                ) &&
            detail.id.isNotBlank()
        ) {
            item {
                val displayTitle = detail.title.ifBlank {
                    stringResource(R.string.detail_untitled)
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    if (onPlay != null) {
                        val playDescription = stringResource(
                            R.string.playback_playItem,
                            displayTitle
                        )
                        MarinerPrimaryButton(
                            text = stringResource(R.string.playback_play),
                            onClick = { onPlay(detail.id, detail.title) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = playDescription }
                        )
                    }
                    if (onDownload != null) {
                        val downloadDescription = stringResource(
                            R.string.detail_downloadItem,
                            displayTitle
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.detail_download),
                            onClick = { onDownload(detail.id, detail.title) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = downloadDescription }
                        )
                    }
                    if (onSubtitles != null) {
                        val subtitlesDescription = stringResource(
                            R.string.subtitles_manageDescription,
                            displayTitle
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.subtitles_title),
                            onClick = { onSubtitles(detail.id, detail.title) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = subtitlesDescription }
                        )
                    }
                    if (onToggleFavorite != null) {
                        val favoriteDescription = stringResource(
                            if (detail.favorited) {
                                R.string.detail_unfavoriteDescription
                            } else {
                                R.string.detail_favoriteDescription
                            },
                            displayTitle
                        )
                        MarinerSecondaryButton(
                            text = stringResource(
                                if (detail.favorited) {
                                    R.string.detail_unfavorite
                                } else {
                                    R.string.detail_favorite
                                }
                            ),
                            onClick = onToggleFavorite,
                            enabled = !favorite.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = favoriteDescription }
                        )
                        favorite.errorMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MarinerPalette.Error,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        }
                    }
                    if (onAddToCollection != null) {
                        val addToCollectionDescription = stringResource(
                            R.string.detail_addToCollectionDescription,
                            displayTitle
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.detail_addToCollection),
                            onClick = { onAddToCollection(detail.id, detail.title) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = addToCollectionDescription }
                        )
                    }
                    if (party.existingPartyId != null && onJoinParty != null) {
                        val joinDescription = stringResource(
                            R.string.party_joinPartyFor,
                            displayTitle
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.party_joinParty),
                            onClick = { onJoinParty(detail.id, detail.title) },
                            enabled = !party.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = joinDescription }
                        )
                    } else if (detail.canStartParty && onStartParty != null) {
                        val startDescription = stringResource(
                            R.string.party_startPartyFor,
                            displayTitle
                        )
                        MarinerSecondaryButton(
                            text = stringResource(R.string.party_startParty),
                            onClick = { onStartParty(detail.id, detail.title) },
                            enabled = !party.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = startDescription }
                        )
                    }
                    party.errorMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.Error,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                }
            }
        }
        detail.overview?.let { overview ->
            item {
                DetailOverviewSection(
                    title = stringResource(R.string.detail_overview),
                    overview = overview
                )
            }
        }
        item {
            DetailMetadataSection(
                title = stringResource(R.string.detail_details),
                rows = detail.metadata
            )
        }
        item {
            DetailGenresSection(
                title = stringResource(R.string.detail_genres),
                genres = detail.genres
            )
        }
        item {
            DetailCreditsSection(
                title = stringResource(R.string.detail_cast),
                credits = detail.cast
            )
        }
        item {
            DetailCreditsSection(
                title = stringResource(R.string.detail_crew),
                credits = detail.crew
            )
        }
        item {
            DetailTextListSection(
                title = stringResource(R.string.detail_companies),
                items = detail.companies
            )
        }
        item {
            DetailTrailersSection(
                title = stringResource(R.string.detail_trailers),
                trailers = detail.trailers
            )
        }
    }
}
