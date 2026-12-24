package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvLoadingState

@Composable
internal fun SeasonDetailLoaded(
    state: TvSeasonDetailState.Loaded,
    frame: TvDetailFrameMetrics,
    listState: LazyListState,
    readingFocus: FocusRequester,
    readingFocused: Boolean,
    onReadingFocusChanged: (Boolean) -> Unit,
    episodeIds: List<String>,
    retryEpisodesFocus: FocusRequester,
    loadMoreFocus: FocusRequester,
    focusRequesters: MutableMap<String, FocusRequester>,
    onTargetFocusChanged: (String, Boolean) -> Unit,
    onRequesterRegistered: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit
) {
    val metrics = frame.layout
    val separator = stringResource(R.string.tvCommon_listSeparator)
    val readingLabel = stringResource(R.string.tvDetail_readingArea)
    val showLabel = stringResource(R.string.tvDetail_show)
    val seasonLabel = stringResource(R.string.tvDetail_season)
    val yearLabel = stringResource(R.string.tvDetail_year)
    val detailRows = state.detail.metadata.filterNot {
        it.label == showLabel || it.label == seasonLabel || it.label == yearLabel
    }
    val metadataLine = tvDetailHeroMetadataLine(
        heroMetadata = state.detail.heroMetadata,
        metadata = state.detail.metadata,
        separator = separator,
        fallbackLabels = setOf(yearLabel),
        excludeValues = listOfNotNull(state.detail.title, state.detail.showTitle)
    )
    val overview = state.detail.overview?.trim()?.takeIf(String::isNotEmpty)
    var overviewOverflowed by remember(state.detail.id) { mutableStateOf(false) }
    TvDetailReadingSurface(
        readingFocus = readingFocus,
        readingFocused = readingFocused,
        readingLabel = readingLabel,
        onReadingFocusChanged = onReadingFocusChanged
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = frame.bottomSafe),
            verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
        ) {
            item(key = "season-hero-${state.detail.id}") {
                TvDetailHeroStage(
                    frame = frame,
                    posterPath = state.detail.posterPath,
                    backdropPath = state.detail.backdropPath,
                    hasArtwork = state.detail.hasArtwork
                ) {
                    TvDetailHeroIdentity(
                        title = state.detail.title,
                        frame = frame,
                        hasArtwork = state.detail.hasArtwork,
                        eyebrow = state.detail.showTitle,
                        metadataLine = metadataLine,
                        genres = state.detail.genres,
                        overview = state.detail.overview,
                        onOverviewOverflow = { overviewOverflowed = it },
                        posterPath = state.detail.posterPath,
                        backdropPath = state.detail.backdropPath
                    )
                }
            }
            item(key = "season-episodes-header") {
                TvDetailContentSlot(
                    contentWidth = frame.contentWidth,
                    modifier = Modifier.padding(top = metrics.sectionGap)
                ) {
                    TvDetailSectionTitleRow(
                        title = stringResource(R.string.tvDetail_episodes),
                        metrics = metrics,
                        trailing = state.total.takeIf { it > 0 }?.toString()
                    )
                }
            }
            if (state.isLoadingEpisodes) {
                item(key = "season-episodes-loading") {
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvLoadingState(
                            message = stringResource(R.string.tvCommon_loading),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else if (state.episodes.isEmpty()) {
                item(key = "season-episodes-empty") {
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        if (state.episodesError != null) {
                            SeasonEpisodesError(
                                message = state.episodesError,
                                metrics = metrics,
                                retryFocus = retryEpisodesFocus,
                                focusRequesters = focusRequesters,
                                onRequesterRegistered = onRequesterRegistered,
                                onRetryEpisodes = onRetryEpisodes,
                                onFocusChanged = onTargetFocusChanged
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.tvDetail_noEpisodes),
                                style = metrics.typography.rowBody,
                                color = MarinerPalette.OnSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = state.episodes,
                    key = { _, episode -> "season-episode:${episode.id}" }
                ) { _, episode ->
                    val requester = remember(episode.id) { FocusRequester() }
                    DisposableEffect(episode.id, requester) {
                        focusRequesters[episode.id] = requester
                        onRequesterRegistered()
                        onDispose {
                            if (focusRequesters[episode.id] === requester) {
                                focusRequesters.remove(episode.id)
                            }
                        }
                    }
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailEpisodeRow(
                            episode = episode,
                            onClick = { onOpenEpisode(episode.id) },
                            onClickLabel = stringResource(
                                R.string.tvDetail_openEpisode,
                                episode.title
                            ),
                            metrics = metrics,
                            modifier = Modifier
                                .focusRequester(requester)
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        onTargetFocusChanged(episode.id, true)
                                    }
                                }
                        )
                    }
                }
                item(key = "season-episodes-footer") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        when {
                            state.episodesError != null -> SeasonEpisodesError(
                                message = state.episodesError,
                                metrics = metrics,
                                retryFocus = retryEpisodesFocus,
                                focusRequesters = focusRequesters,
                                onRequesterRegistered = onRequesterRegistered,
                                onRetryEpisodes = onRetryEpisodes,
                                onFocusChanged = onTargetFocusChanged
                            )
                            state.hasMore -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
                            ) {
                                state.loadMoreError?.let { message ->
                                    TvDetailInlineMessage(message = message)
                                }
                                DisposableEffect(loadMoreFocus) {
                                    focusRequesters[EPISODES_LOAD_MORE_FOCUS_KEY] = loadMoreFocus
                                    onRequesterRegistered()
                                    onDispose {
                                        if (focusRequesters[EPISODES_LOAD_MORE_FOCUS_KEY] ===
                                            loadMoreFocus
                                        ) {
                                            focusRequesters.remove(EPISODES_LOAD_MORE_FOCUS_KEY)
                                        }
                                    }
                                }
                                TvDetailActionButton(
                                    text = stringResource(
                                        if (state.isLoadingMore) {
                                            R.string.tvCommon_loadingMore
                                        } else {
                                            R.string.tvCommon_loadMore
                                        }
                                    ),
                                    onClick = onLoadMore,
                                    metrics = metrics,
                                    modifier = Modifier
                                        .focusRequester(loadMoreFocus)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                onTargetFocusChanged(
                                                    EPISODES_LOAD_MORE_FOCUS_KEY,
                                                    true
                                                )
                                            }
                                        }
                                        .testTag(EPISODES_LOAD_MORE_TEST_TAG),
                                    enabled = !state.isLoadingMore,
                                    primary = false
                                )
                            }
                            else -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
                            ) {
                                state.loadMoreError?.let { message ->
                                    TvDetailInlineMessage(message = message)
                                }
                                Text(
                                    text = stringResource(R.string.tvDetail_endOfEpisodes),
                                    style = metrics.typography.chromeLabel,
                                    color = MarinerPalette.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (overviewOverflowed && overview != null) {
                item(key = "season-overview") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailOverviewSection(
                            title = stringResource(R.string.tvDetail_overview),
                            overview = overview,
                            metrics = metrics
                        )
                    }
                }
            }
            if (detailRows.isNotEmpty()) {
                item(key = "season-details") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailMetadataSection(
                            title = stringResource(R.string.tvDetail_details),
                            rows = detailRows,
                            metrics = metrics
                        )
                    }
                }
            }
            if (state.detail.cast.isNotEmpty()) {
                item(key = "season-cast-header") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailSectionHeader(
                            title = stringResource(R.string.tvDetail_cast),
                            metrics = metrics
                        )
                    }
                }
                itemsIndexed(
                    items = state.detail.cast,
                    key = { index, credit -> "season-cast:$index:${credit.id}" }
                ) { _, credit ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailCreditRow(credit = credit, metrics = metrics)
                    }
                }
            }
            if (state.detail.crew.isNotEmpty()) {
                item(key = "season-crew-header") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailSectionHeader(
                            title = stringResource(R.string.tvDetail_crew),
                            metrics = metrics
                        )
                    }
                }
                itemsIndexed(
                    items = state.detail.crew,
                    key = { index, credit -> "season-crew:$index:${credit.id}" }
                ) { _, credit ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailCreditRow(credit = credit, metrics = metrics)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeasonEpisodesError(
    message: String,
    metrics: TvDetailLayoutMetrics,
    retryFocus: FocusRequester,
    focusRequesters: MutableMap<String, FocusRequester>,
    onRequesterRegistered: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onFocusChanged: (String, Boolean) -> Unit
) {
    DisposableEffect(retryFocus) {
        focusRequesters[EPISODES_RETRY_FOCUS_KEY] = retryFocus
        onRequesterRegistered()
        onDispose {
            if (focusRequesters[EPISODES_RETRY_FOCUS_KEY] === retryFocus) {
                focusRequesters.remove(EPISODES_RETRY_FOCUS_KEY)
            }
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
    ) {
        TvDetailInlineMessage(message = message)
        TvDetailActionButton(
            text = stringResource(R.string.tvCommon_retry),
            onClick = onRetryEpisodes,
            metrics = metrics,
            modifier = Modifier
                .focusRequester(retryFocus)
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) {
                        onFocusChanged(EPISODES_RETRY_FOCUS_KEY, true)
                    }
                },
            primary = false
        )
    }
}

internal const val EPISODES_LOAD_MORE_TEST_TAG = "tv-detail-load-more"
