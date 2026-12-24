package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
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
    focusRequesters: MutableMap<String, FocusRequester>,
    onSeasonFocusChanged: (String, Boolean) -> Unit,
    onRequesterRegistered: () -> Unit,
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
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = frame.bottomSafe),
            verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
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
                    val requester = remember(season.id) { FocusRequester() }
                    DisposableEffect(season.id, requester) {
                        focusRequesters[season.id] = requester
                        onRequesterRegistered()
                        onDispose {
                            if (focusRequesters[season.id] === requester) {
                                focusRequesters.remove(season.id)
                            }
                        }
                    }
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailSeasonRow(
                            season = season,
                            onClick = { onOpenSeason(season.id) },
                            onClickLabel = stringResource(
                                R.string.tvDetail_openSeason,
                                season.title
                            ),
                            metrics = metrics,
                            modifier = Modifier
                                .focusRequester(requester)
                                .onFocusChanged { state ->
                                    if (state.isFocused) {
                                        onSeasonFocusChanged(season.id, true)
                                    }
                                }
                        )
                    }
                }
            }
            if (overviewOverflowed && overview != null) {
                item(key = "show-overview") {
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
                item(key = "show-details") {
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
            if (detail.cast.isNotEmpty()) {
                item(key = "show-cast-header") {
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
                    items = detail.cast,
                    key = { index, credit -> "show-cast:$index:${credit.id}" }
                ) { _, credit ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailCreditRow(credit = credit, metrics = metrics)
                    }
                }
            }
            if (detail.crew.isNotEmpty()) {
                item(key = "show-crew-header") {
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
                    items = detail.crew,
                    key = { index, credit -> "show-crew:$index:${credit.id}" }
                ) { _, credit ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailCreditRow(credit = credit, metrics = metrics)
                    }
                }
            }
        }
    }
}
