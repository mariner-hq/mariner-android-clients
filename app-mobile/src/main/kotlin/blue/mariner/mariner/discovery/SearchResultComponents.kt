package blue.mariner.mariner.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.people.PersonInitialsAvatar

@Composable
internal fun SearchPeopleOnlyNotice(
    message: String,
    onViewPeople: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2f,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = MarinerSpacing.md,
                    end = MarinerSpacing.xs,
                    top = MarinerSpacing.sm,
                    bottom = MarinerSpacing.sm
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.search_noMediaFoundTitle),
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    }
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            MarinerSecondaryButton(
                text = stringResource(R.string.search_viewPeople),
                onClick = onViewPeople,
                modifier = Modifier.testTag("search-view-people")
            )
        }
    }
}

@Composable
internal fun SearchSuggestionButton(suggestion: String, onSuggestionClick: (String) -> Unit) {
    val actionLabel = stringResource(R.string.search_suggestionAction, suggestion)
    TextButton(
        onClick = { onSuggestionClick(suggestion) },
        modifier = Modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("search-suggestion")
            .semantics { contentDescription = actionLabel },
        contentPadding = PaddingValues(
            horizontal = MarinerSpacing.sm,
            vertical = MarinerSpacing.xs
        ),
        colors = ButtonDefaults.textButtonColors(contentColor = MarinerPalette.PortLight)
    ) {
        Text(
            text = stringResource(R.string.search_suggestion, suggestion),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
internal fun SearchMediaCard(
    entry: DiscoveryEntryUi,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
    compact: Boolean = false
) {
    val title = entry.title.ifBlank { stringResource(R.string.detail_untitled) }
    val separator = stringResource(R.string.common_listSeparator)
    val kindLabel = stringResource(
        if (entry.kind == DiscoveryEntryKind.Show) {
            R.string.search_kindTv
        } else {
            R.string.search_kindMovie
        }
    )
    val metadata = listOfNotNull(entry.subtitle, entry.metadata)
        .joinToString(separator)
        .takeIf { it.isNotEmpty() }
    val posterPath = entry.posterPath?.trim()?.takeIf(String::isNotEmpty)
    val backdropPath = entry.backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val artworkPath = posterPath ?: backdropPath ?: entry.artworkPath
    val rendition = if (posterPath != null) {
        MarinerImageRendition.Card
    } else {
        MarinerImageRendition.Backdrop
    }
    val artworkDescription = if (artworkPath == null) {
        stringResource(R.string.home_noPosterDescription)
    } else {
        null
    }
    val openLabel = stringResource(R.string.search_openItem, title)
    val onClick = {
        when (entry.kind) {
            DiscoveryEntryKind.Show -> onOpenShow(entry.id)
            DiscoveryEntryKind.Item -> onOpenItem(entry.id)
        }
    }
    val cardModifier = modifier
        .fillMaxWidth()
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .testTag("search-result-card")
        .clickable(
            role = Role.Button,
            onClickLabel = openLabel,
            onClick = onClick
        )
        .semantics(mergeDescendants = true) {}
    if (compact) {
        Row(
            modifier = cardModifier,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchArtwork(
                path = artworkPath,
                description = artworkDescription,
                rendition = rendition,
                modifier = Modifier
                    .width(MarinerSpacing.minTouchTarget)
                    .aspectRatio(2f / 3f)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                SearchCardCopy(
                    kindLabel = kindLabel,
                    title = title,
                    metadata = metadata
                )
            }
        }
    } else if (horizontal) {
        Row(
            modifier = cardModifier,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            SearchArtwork(
                path = artworkPath,
                description = artworkDescription,
                rendition = rendition,
                modifier = Modifier
                    .width(MarinerSpacing.minTouchTarget * 2.5f)
                    .aspectRatio(2f / 3f)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                SearchCardCopy(
                    kindLabel = kindLabel,
                    title = title,
                    metadata = metadata
                )
            }
        }
    } else {
        Column(
            modifier = cardModifier,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            SearchArtwork(
                path = artworkPath,
                description = artworkDescription,
                rendition = rendition,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
            )
            SearchCardCopy(
                kindLabel = kindLabel,
                title = title,
                metadata = metadata
            )
        }
    }
}

@Composable
private fun SearchArtwork(
    path: String?,
    description: String?,
    rendition: MarinerImageRendition,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2f,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MarinerPalette.MaritimeInner)
        ) {
            MarinerRemoteImage(
                path = path,
                contentDescription = description,
                rendition = rendition,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun SearchCardCopy(kindLabel: String, title: String, metadata: String?) {
    Text(
        text = kindLabel,
        style = MaterialTheme.typography.labelMedium,
        color = MarinerPalette.PortLight
    )
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MarinerPalette.OnSurface
    )
    metadata?.let { text ->
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
internal fun SearchPersonRow(
    person: PersonUi,
    onClickLabel: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(MarinerRadius.large)
    val clickModifier = if (onClick != null) {
        Modifier
            .clip(shape)
            .clickable(
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick
            )
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("search-person-row")
            .then(clickModifier)
            .semantics(mergeDescendants = true) {},
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2f,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            PersonInitialsAvatar(
                initials = initialsFor(person.name),
                headshotPath = person.headshotPath
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                person.subtitle?.takeIf(String::isNotBlank)?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun SearchFooter(result: SearchResultState.Success, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MarinerSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            result.loadMoreError != null -> MarinerInlineError(
                message = result.loadMoreError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onLoadMore
            )
            result.hasMore -> MarinerSecondaryButton(
                text = stringResource(
                    if (result.isLoadingMore) {
                        R.string.common_loadingMore
                    } else {
                        R.string.common_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.testTag("search-load-more"),
                enabled = !result.isLoadingMore
            )
            else -> Text(
                text = stringResource(R.string.search_endOfResults),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun SearchMessageState(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        ),
        content = content
    )
}

@Composable
internal fun SearchDiscoveryState(modifier: Modifier = Modifier) {
    SearchMessageState(modifier = modifier) {
        MarinerMessage(
            title = stringResource(R.string.search_initialTitle),
            message = stringResource(R.string.search_initialMessage)
        )
    }
}

@Composable
internal fun SearchEmptyState(
    result: SearchResultState.Success,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    SearchMessageState(modifier = modifier) {
        result.suggestion?.let { suggestion ->
            SearchSuggestionButton(suggestion, onSuggestionClick)
        }
        MarinerMessage(
            title = stringResource(R.string.search_noResultsTitle),
            message = stringResource(R.string.search_noResultsMessage, result.query),
            titleModifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
internal fun SearchTabEmptyState(
    presentation: SearchPresentation.TabEmpty,
    onSuggestionClick: (String) -> Unit,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier
) {
    val scopeLabel = searchScopeLabel(presentation.scope)
    SearchMessageState(modifier = modifier) {
        presentation.result.suggestion?.let { suggestion ->
            SearchSuggestionButton(suggestion, onSuggestionClick)
        }
        MarinerMessage(
            title = stringResource(R.string.search_tabEmptyTitle, scopeLabel),
            message = stringResource(R.string.search_tabEmptyBody),
            actionText = stringResource(R.string.search_showAllResults),
            onAction = { onScopeChange(SearchScope.All) },
            titleModifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
internal fun SearchFilteredEmptyState(
    presentation: SearchPresentation.FilteredEmptyYet,
    onSuggestionClick: (String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scopeLabel = searchScopeLabel(presentation.scope)
    val title = if (presentation.scope == SearchScope.All) {
        stringResource(R.string.search_noResultsTitle)
    } else {
        stringResource(R.string.search_tabEmptyYetTitle, scopeLabel)
    }
    SearchMessageState(modifier = modifier) {
        presentation.result.suggestion?.let { suggestion ->
            SearchSuggestionButton(suggestion, onSuggestionClick)
        }
        MarinerMessage(
            title = title,
            message = stringResource(R.string.search_tabEmptyYetBody),
            titleModifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        SearchFooter(result = presentation.result, onLoadMore = onLoadMore)
    }
}
