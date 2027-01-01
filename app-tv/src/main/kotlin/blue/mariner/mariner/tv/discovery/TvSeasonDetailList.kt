package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
    listFocus: TvDetailListFocus,
    creditsFocus: TvCreditFocus,
    onTargetFocused: (String) -> Unit,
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
        TvDetailList(
            frame = frame,
            listState = listState,
            creditsFocus = creditsFocus,
            detailId = state.detail.id,
            overview = overview.takeIf { overviewOverflowed },
            metadata = detailRows,
            cast = state.detail.cast,
            crew = state.detail.crew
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
            } else {
                itemsIndexed(
                    items = state.episodes,
                    key = { _, episode -> "season-episode:${episode.id}" }
                ) { _, episode ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailEpisodeRow(
                            episode = episode,
                            onClick = { onOpenEpisode(episode.id) },
                            onClickLabel = stringResource(
                                R.string.tvDetail_openEpisode,
                                episode.title
                            ),
                            metrics = metrics,
                            modifier = Modifier.detailTarget(
                                listFocus,
                                episode.id,
                                onTargetFocused
                            )
                        )
                    }
                }
                item(key = "season-episodes-footer") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = if (state.episodes.isEmpty()) {
                            Modifier
                        } else {
                            Modifier.padding(top = metrics.sectionGap)
                        }
                    ) {
                        SeasonEpisodesFooter(
                            state = state,
                            metrics = metrics,
                            listFocus = listFocus,
                            onTargetFocused = onTargetFocused,
                            onRetryEpisodes = onRetryEpisodes,
                            onLoadMore = onLoadMore
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonEpisodesFooter(
    state: TvSeasonDetailState.Loaded,
    metrics: TvDetailLayoutMetrics,
    listFocus: TvDetailListFocus,
    onTargetFocused: (String) -> Unit,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
    ) {
        val empty = state.episodes.isEmpty()
        val error = state.episodesError ?: state.loadMoreError?.takeUnless { empty }
        error?.let { TvDetailInlineMessage(message = it) }
        when {
            state.episodesError != null -> TvDetailActionButton(
                text = stringResource(R.string.tvCommon_retry),
                onClick = onRetryEpisodes,
                metrics = metrics,
                modifier = Modifier.detailTarget(
                    listFocus,
                    EPISODES_RETRY_FOCUS_KEY,
                    onTargetFocused
                ),
                primary = false
            )
            empty -> Text(
                text = stringResource(R.string.tvDetail_noEpisodes),
                style = metrics.typography.rowBody,
                color = MarinerPalette.OnSurfaceVariant
            )
            state.hasMore -> TvDetailActionButton(
                text = stringResource(
                    if (state.isLoadingMore) {
                        R.string.tvCommon_loadingMore
                    } else {
                        R.string.tvCommon_loadMore
                    }
                ),
                onClick = onLoadMore,
                metrics = metrics,
                modifier = Modifier.detailTarget(
                    listFocus,
                    EPISODES_LOAD_MORE_FOCUS_KEY,
                    onTargetFocused
                )
                    .testTag(EPISODES_LOAD_MORE_TEST_TAG),
                enabled = !state.isLoadingMore,
                primary = false
            )
            else -> Text(
                text = stringResource(R.string.tvDetail_endOfEpisodes),
                style = metrics.typography.chromeLabel,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}

internal const val EPISODES_LOAD_MORE_TEST_TAG = "tv-detail-load-more"
