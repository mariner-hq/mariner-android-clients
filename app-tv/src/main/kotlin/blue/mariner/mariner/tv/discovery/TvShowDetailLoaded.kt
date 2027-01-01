package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.tv.R

@Composable
internal fun ShowDetailLoaded(
    detail: TvShowDetailUi,
    frame: TvDetailFrameMetrics,
    listState: LazyListState,
    readingFocus: FocusRequester,
    readingFocused: Boolean,
    onReadingFocusChanged: (Boolean) -> Unit,
    listFocus: TvDetailListFocus,
    creditsFocus: TvCreditFocus,
    onTargetFocused: (String) -> Unit,
    onOpenSeason: (String) -> Unit
) {
    val metrics = frame.layout
    val separator = stringResource(R.string.tvCommon_listSeparator)
    val readingLabel = stringResource(R.string.tvDetail_readingArea)
    val yearLabel = stringResource(R.string.tvDetail_year)
    val contentRatingLabel = stringResource(R.string.tvDetail_contentRating)
    val averageRuntimeLabel = stringResource(R.string.tvDetail_averageRuntime)
    val detailRows = detail.metadata.filterNot {
        it.label == yearLabel ||
            it.label == contentRatingLabel ||
            it.label == averageRuntimeLabel
    }
    val metadataLine = tvDetailHeroMetadataLine(
        heroMetadata = detail.heroMetadata,
        metadata = detail.metadata,
        separator = separator,
        fallbackLabels = setOf(yearLabel, contentRatingLabel, averageRuntimeLabel),
        excludeValues = listOf(detail.title)
    )
    val overview = detail.overview?.trim()?.takeIf(String::isNotEmpty)
    var overviewOverflowed by remember(detail.id) { mutableStateOf(false) }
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
            detailId = detail.id,
            overview = overview.takeIf { overviewOverflowed },
            metadata = detailRows,
            cast = detail.cast,
            crew = detail.crew
        ) {
            item(key = "show-hero-${detail.id}") {
                TvDetailHeroStage(
                    frame = frame,
                    posterPath = detail.posterPath,
                    backdropPath = detail.backdropPath,
                    hasArtwork = detail.hasArtwork
                ) {
                    TvDetailHeroIdentity(
                        title = detail.title,
                        frame = frame,
                        hasArtwork = detail.hasArtwork,
                        metadataLine = metadataLine,
                        genres = detail.genres,
                        overview = detail.overview,
                        onOverviewOverflow = { overviewOverflowed = it },
                        posterPath = detail.posterPath,
                        backdropPath = detail.backdropPath
                    )
                }
            }
            if (detail.seasons.isNotEmpty()) {
                item(key = "show-seasons-header") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailSectionHeader(
                            title = stringResource(R.string.tvDetail_seasons),
                            metrics = metrics
                        )
                    }
                }
                itemsIndexed(
                    items = detail.seasons,
                    key = { index, season -> "show-season:$index:${season.id}" }
                ) { _, season ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailSeasonRow(
                            season = season,
                            onClick = { onOpenSeason(season.id) },
                            onClickLabel = stringResource(
                                R.string.tvDetail_openSeason,
                                season.title
                            ),
                            metrics = metrics,
                            modifier = Modifier.detailTarget(
                                listFocus,
                                season.id,
                                onTargetFocused
                            )
                        )
                    }
                }
            }
        }
    }
}
