package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerHeadshotAvatar
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.account.TvAvatarCatalog
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvMediaCard
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.tvActionFocusRing
import blue.mariner.mariner.tv.components.tvRowFocus
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import kotlinx.coroutines.flow.first

@Composable
internal fun TvSearchResults(
    result: TvSearchResultState.Success,
    fallbackFocus: FocusRequester,
    onLoadMore: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val suggestionFocus = remember { FocusRequester() }
    val itemFocus = remember { FocusRequester() }
    val shelf = rememberLazyListState()
    val peopleShelf = rememberLazyListState()
    val personFocus = remember { FocusRequester() }
    val openPerson = LocalTvOpenPerson.current
    var openedPerson by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedIndex by rememberSaveable { mutableIntStateOf(-1) }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Appending results keeps the fast index path. Back can restore a reordered shelf.
    val targetIndex = when {
        focusedKey == null -> 0
        result.items.getOrNull(focusedIndex)?.dedupeKey == focusedKey -> focusedIndex
        else -> result.items.indexOfFirst { it.dedupeKey == focusedKey }.coerceAtLeast(0)
    }
    val loadMoreFocus = remember { FocusRequester() }
    var loadMoreRequested by remember { mutableStateOf(false) }
    var entered by remember(result.suggestion) { mutableStateOf(false) }
    val prefetch = rememberPagePrefetch(
        result.items.size.takeIf { it > 0 } ?: result.people.size,
        result.hasMore && !result.isLoadingMore && result.loadMoreError == null,
        onLoadMore
    )
    val hasLoadedResults = result.items.isNotEmpty() || result.people.isNotEmpty()
    val resultCount = result.total.takeIf { it > 0 }
        ?: (result.items.size + result.people.size).toLong()
    val navigation = LocalTvNavigationFocusScope.current
    LaunchedEffect(
        result.suggestion,
        result.items.isEmpty(),
        result.isLoadingMore,
        result.loadMoreError,
        result.hasMore,
        result.nextOffset
    ) {
        if (entered && !loadMoreRequested) return@LaunchedEffect
        entered = true
        val firstResultFocus = when {
            result.suggestion != null && (focusedKey == null || result.items.isEmpty()) ->
                suggestionFocus
            result.items.isNotEmpty() -> itemFocus
            else -> fallbackFocus
        }
        val returningToPager = !result.isLoadingMore &&
            result.hasMore &&
            loadMoreRequested
        if (!result.isLoadingMore) loadMoreRequested = false
        if (navigation?.railOwnsDeliberateFocus == true) return@LaunchedEffect
        val personIndex = openedPerson?.let { id -> result.people.indexOfFirst { it.id == id } }
        if (personIndex != null && personIndex >= 0) {
            peopleShelf.awaitLayout(personIndex)
            if (peopleShelf.layoutInfo.visibleItemsInfo.none { it.index == personIndex }) {
                peopleShelf.scrollToItem(personIndex)
            }
            personFocus.requestFocus()
            openedPerson = null
        } else if (returningToPager) {
            loadMoreFocus.requestFocus()
        } else {
            if (firstResultFocus == itemFocus) {
                shelf.awaitLayout(targetIndex)
                if (shelf.layoutInfo.visibleItemsInfo.none { it.index == targetIndex }) {
                    shelf.scrollToItem(targetIndex)
                }
            }
            firstResultFocus.requestFocus()
        }
    }
    if (!hasLoadedResults && result.suggestion == null) {
        TvEmptyState(
            title = stringResource(R.string.tvSearch_noResultsTitle),
            message = stringResource(R.string.tvSearch_noResultsMessage, result.query),
            modifier = modifier
        )
        return
    }
    Column(
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (loadMoreRequested && event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown ->
                            loadMoreRequested = false
                    }
                }
                false
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (result.items.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.tvSearch_items),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.OnSurface
                )
            }
            if (hasLoadedResults) {
                Text(
                    text = stringResource(R.string.tvSearch_resultCount, resultCount),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            result.suggestion?.let { suggestion ->
                TvActionButton(
                    text = stringResource(R.string.tvSearch_suggestion, suggestion),
                    onClick = { onSuggestionClick(suggestion) },
                    modifier = Modifier.focusRequester(suggestionFocus)
                        .onFocusChanged { if (it.isFocused) focusedKey = null },
                    primary = false,
                    onClickLabel = stringResource(R.string.tvSearch_suggestionAction, suggestion)
                )
            }
        }
        if (result.items.isNotEmpty()) {
            SearchShelf(minimumSlots = 4, state = shelf) { width ->
                itemsIndexed(result.items, key = { _, item -> item.dedupeKey }) { index, item ->
                    val target = if (index == targetIndex) {
                        Modifier.focusRequester(itemFocus)
                    } else {
                        Modifier
                    }
                    val backdrop = item.backdropPath?.trim()?.takeIf(String::isNotEmpty)
                    TvMediaCard(
                        title = item.title,
                        subtitle = item.subtitle,
                        metadata = item.metadata,
                        artworkPath = backdrop ?: item.artworkPath,
                        artworkDescription = if (item.hasArtwork) null else noArtwork,
                        onClickLabel = stringResource(R.string.tvBrowse_openEntry, item.title),
                        onClick = {
                            when (item.kind) {
                                TvEntryKind.Show -> onOpenShow(item.id)
                                TvEntryKind.Item -> onOpenItem(item.id)
                            }
                        },
                        modifier = Modifier.width(width).then(target).tvRowFocus(index > 0)
                            .onFocusChanged {
                                if (it.isFocused) {
                                    focusedIndex = index
                                    focusedKey = item.dedupeKey
                                    prefetch(index, 2)
                                }
                            }
                    )
                }
            }
        }
        if (result.people.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                Text(
                    text = stringResource(R.string.tvSearch_people),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.OnSurface
                )
                if (openPerson == null) {
                    Text(
                        text = stringResource(R.string.tvSearch_peopleReadOnly),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
            SearchShelf(minimumSlots = 6, state = peopleShelf) { width ->
                itemsIndexed(result.people, key = { _, person -> person.id }) { index, person ->
                    val target = if (person.id == openedPerson) {
                        Modifier.focusRequester(personFocus)
                    } else {
                        Modifier
                    }
                    val action = if (openPerson != null) {
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.tvBrowse_openEntry, person.name)
                        ) {
                            openedPerson = person.id
                            openPerson(person.id)
                        }
                    } else {
                        Modifier.focusable()
                    }
                    TvSearchPerson(
                        person,
                        Modifier.width(width).tvRowFocus(index > 0).then(target)
                            .onFocusChanged {
                                if (it.isFocused && result.items.isEmpty()) prefetch(index, 2)
                            },
                        action
                    )
                }
            }
        }
        result.loadMoreError?.let { message ->
            TvNoticeBanner(message = message, accent = MarinerPalette.Error)
        }
        if (result.hasMore) {
            TvActionButton(
                text = stringResource(
                    if (result.isLoadingMore) {
                        R.string.tvCommon_loadingMore
                    } else {
                        R.string.tvCommon_loadMore
                    }
                ),
                onClick = {
                    loadMoreRequested = true
                    onLoadMore()
                },
                modifier = Modifier.focusRequester(loadMoreFocus),
                enabled = !result.isLoadingMore,
                primary = false
            )
        } else if (hasLoadedResults) {
            Text(
                text = stringResource(R.string.tvSearch_endOfResults),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}

private suspend fun LazyListState.awaitLayout(index: Int) {
    snapshotFlow { layoutInfo.totalItemsCount }.first { it > index }
}

/** Fit whole cards at rest so a partial face or title never sits at the screen edge. */
@Composable
private fun SearchShelf(
    minimumSlots: Int,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.(Dp) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = MarinerSpacing.md
        val slots = if (LocalDensity.current.fontScale > 1.3f) minimumSlots + 1 else minimumSlots
        val minimum = MarinerSpacing.minTouchTarget * slots
        val columns = ((maxWidth + gap) / (minimum + gap)).toInt().coerceAtLeast(1)
        val width = (maxWidth - gap * (columns - 1)) / columns
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(gap)) {
            content(width)
        }
    }
}

@Composable
private fun TvSearchPerson(person: TvPersonUi, modifier: Modifier, action: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .tvActionFocusRing(
                focused,
                RoundedCornerShape(MarinerRadius.medium),
                MarinerPalette.FocusRing,
                MarinerPalette.FocusRingSeparator
            )
            .onFocusChanged { focused = it.isFocused }
            .semantics(mergeDescendants = true) {}
            .focusProperties { canFocus = true }
            .then(action)
            .padding(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        MarinerHeadshotAvatar(
            initials = TvAvatarCatalog.initialsFor(person.name),
            headshotPath = person.headshotPath,
            modifier = Modifier.size(MarinerSpacing.minTouchTarget)
        )
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
            Text(
                person.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurface
            )
            person.subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}
