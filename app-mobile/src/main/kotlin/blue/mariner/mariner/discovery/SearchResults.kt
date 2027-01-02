package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing

/** Measured layout for the adaptive artwork-first search results grid. */
internal object SearchLayoutMetrics {
    private const val MAX_MEDIA_COLUMNS = 4
    private const val ACCESSIBILITY_TEXT_SCALE = 1.5f
    private const val MAX_CARD_TEXT_SCALE = 1.25f

    private val minMediaCardWidth: Dp = MarinerSpacing.minTouchTarget * 2.75f

    fun horizontalPadding(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.xxl
        } else {
            MarinerSpacing.lg
        }

    fun gridGap(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.lg
        } else {
            MarinerSpacing.md
        }

    fun usesAccessibleLayout(fontScale: Float): Boolean = fontScale >= ACCESSIBILITY_TEXT_SCALE

    fun mediaColumns(viewportWidth: Dp, horizontalPadding: Dp, gap: Dp, fontScale: Float): Int {
        if (usesAccessibleLayout(fontScale)) return 1
        val available = (viewportWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
        val minWidth = minMediaCardWidth * fontScale.coerceIn(1f, MAX_CARD_TEXT_SCALE)
        val columns = ((available + gap) / (minWidth + gap)).toInt()
        return columns.coerceIn(1, MAX_MEDIA_COLUMNS)
    }
}

@Composable
internal fun SearchResultsGrid(
    presentation: SearchPresentation.Results,
    listState: LazyGridState,
    compact: Boolean,
    onLoadMore: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenPerson: ((String, String) -> Unit)?,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier
) {
    val result = presentation.result
    val scope = presentation.scope
    ListingPagination(
        enabled = scope != SearchScope.People &&
            result.hasMore &&
            !result.isLoadingMore &&
            !result.isRefreshing &&
            result.refreshError == null &&
            result.loadMoreError == null,
        boundary = result.nextOffset.toLong(),
        onLoadMore = onLoadMore,
        footerAnchor = listState::footerAnchor
    )
    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val fontScale = LocalDensity.current.fontScale
        val horizontalPadding = SearchLayoutMetrics.horizontalPadding(maxWidth)
        val gap = SearchLayoutMetrics.gridGap(maxWidth)
        // A poster plus its caption can exceed the remaining height on short phones.
        val shortPhone = maxWidth < MarinerSpacing.navigationRailMinWidth &&
            maxHeight < MarinerSpacing.minTouchTarget * 8
        val columns = if (compact || shortPhone) {
            1
        } else {
            SearchLayoutMetrics.mediaColumns(
                viewportWidth = maxWidth,
                horizontalPadding = horizontalPadding,
                gap = gap,
                fontScale = fontScale
            )
        }
        val horizontal = shortPhone || SearchLayoutMetrics.usesAccessibleLayout(fontScale)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("search-results"),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = if (compact) MarinerSpacing.xs else MarinerSpacing.sm,
                bottom = if (compact) MarinerSpacing.md else MarinerSpacing.xxl
            ),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else gap),
            verticalArrangement = Arrangement.spacedBy(
                if (compact) MarinerSpacing.sm else MarinerSpacing.md
            )
        ) {
            item(
                key = "search-results-header",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                SearchResultsHeader(
                    presentation = presentation,
                    compact = compact,
                    onSuggestionClick = onSuggestionClick
                )
            }
            if (!compact &&
                scope == SearchScope.All &&
                presentation.items.isEmpty() &&
                presentation.people.isNotEmpty() &&
                !result.hasMore
            ) {
                item(
                    key = "search-people-only",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    val message = if (presentation.people.size == 1) {
                        stringResource(R.string.search_noMediaFoundOne)
                    } else {
                        stringResource(R.string.search_noMediaFoundMany, presentation.people.size)
                    }
                    SearchPeopleOnlyNotice(
                        message = message,
                        onViewPeople = { onScopeChange(SearchScope.People) }
                    )
                }
            }
            if (presentation.items.isNotEmpty()) {
                itemsIndexed(
                    items = presentation.items,
                    key = { index, item -> "${item.dedupeKey}-$index" },
                    span = { _, _ ->
                        if (compact) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                    }
                ) { _, item ->
                    SearchMediaCard(
                        entry = item,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow,
                        horizontal = horizontal,
                        compact = compact
                    )
                }
            }
            if (presentation.people.isNotEmpty()) {
                item(
                    key = "search-people-heading",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    MarinerSectionHeader(
                        title = stringResource(R.string.search_people),
                        modifier = Modifier
                            .padding(top = if (compact) MarinerSpacing.xs else MarinerSpacing.sm)
                            .testTag("search-people-heading")
                    )
                }
                itemsIndexed(
                    items = presentation.people,
                    key = { index, person -> "person-${person.id}-$index" },
                    span = { _, _ -> GridItemSpan(maxLineSpan) }
                ) { _, person ->
                    val openPerson = onOpenPerson
                    SearchPersonRow(
                        person = person,
                        onClickLabel = openPerson?.let {
                            stringResource(R.string.search_openPerson, person.name)
                        },
                        onClick = openPerson?.let { callback ->
                            { callback(person.id, person.name) }
                        }
                    )
                }
            }
            if (scope != SearchScope.People &&
                (presentation.items.isNotEmpty() || result.hasMore || result.loadMoreError != null)
            ) {
                item(
                    key = "search-footer",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    SearchFooter(result = result, onLoadMore = onLoadMore)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchResultsHeader(
    presentation: SearchPresentation.Results,
    compact: Boolean,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val countText = if (presentation.result.hasMore) {
        stringResource(R.string.search_resultCountShown, presentation.count)
    } else {
        stringResource(R.string.search_resultCount, presentation.count)
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        if (!compact && presentation.items.isNotEmpty()) {
            MarinerSectionHeader(
                title = when (presentation.scope) {
                    SearchScope.Movies, SearchScope.Tv -> searchScopeLabel(presentation.scope)
                    else -> stringResource(R.string.search_items)
                },
                modifier = Modifier.align(
                    Alignment.CenterVertically
                ).testTag("search-media-heading")
            )
        }
        Text(
            text = countText,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically).semantics {
                liveRegion = LiveRegionMode.Polite
            }
        )
        presentation.result.suggestion?.let { suggestion ->
            SearchSuggestionButton(
                suggestion = suggestion,
                onSuggestionClick = onSuggestionClick
            )
        }
    }
}
