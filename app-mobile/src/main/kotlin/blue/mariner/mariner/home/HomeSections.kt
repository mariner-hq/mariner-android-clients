package blue.mariner.mariner.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.party.PartyArtworkPlaceholder
import blue.mariner.mariner.party.PartyAvatar
import blue.mariner.mariner.party.PartyBadge
import kotlin.math.roundToInt

@Composable
internal fun HomeLoaded(
    state: HomeState.Loaded,
    onRefresh: () -> Unit,
    onOpenLibrary: (HomeLibraryUi) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier,
    partySpotlight: PartySummary? = null,
    onOpenParty: (String) -> Unit = {},
    partyInvite: HomeTogetherInvite? = null,
    partyInviteBusy: Boolean = false,
    partyInviteError: String? = null,
    onStartParty: () -> Unit = {}
) {
    if (state.content.isEmpty &&
        state.content.libraries.isEmpty() &&
        partySpotlight == null &&
        partyInvite == null
    ) {
        EmptyHome(
            hasLibraries = state.content.hasLibraries,
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier
        )
        return
    }
    val loadingDescription = stringResource(R.string.home_loadingAccessibility)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xxl)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                HomeRefreshButton(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh
                )
            }
        }
        if (state.isRefreshing) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics { contentDescription = loadingDescription },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
        state.refreshError?.let { message ->
            item {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        if (partySpotlight != null) {
            item {
                PartySpotlightCard(
                    room = partySpotlight,
                    onOpen = { onOpenParty(partySpotlight.id) }
                )
            }
        } else if (partyInvite != null) {
            item {
                HomePartyInviteCard(
                    invite = partyInvite,
                    busy = partyInviteBusy,
                    errorMessage = partyInviteError,
                    onStartParty = onStartParty
                )
            }
        }
        if (state.content.libraries.isNotEmpty()) {
            item {
                SectionTitle(text = stringResource(R.string.home_libraries))
            }
            items(
                items = state.content.libraries,
                key = { "library-${it.id}" }
            ) { library ->
                MarinerListRow(
                    title = library.name,
                    subtitle = library.typeLabel,
                    trailingText = library.itemCountLabel,
                    onClick = { onOpenLibrary(library) }
                )
            }
        }
        if (state.content.featured.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_featured),
                    cards = state.content.featured,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
        if (state.content.continueWatching.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_continueWatching),
                    cards = state.content.continueWatching,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
        if (state.content.upNext.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_upNext),
                    cards = state.content.upNext,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
        if (state.content.favorites.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_favorites),
                    cards = state.content.favorites,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
        if (state.content.recentlyAdded.isNotEmpty()) {
            item {
                SectionTitle(text = stringResource(R.string.home_recentlyAdded))
            }
            items(state.content.recentlyAdded) { row ->
                RecentlyAddedRow(
                    row = row,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}

@Composable
private fun EmptyHome(
    hasLibraries: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.home_emptyTitle),
            message = stringResource(
                if (hasLibraries) R.string.home_emptyNoItems else R.string.home_emptyNoLibraries
            )
        )
        Spacer(modifier = Modifier.height(MarinerSpacing.sm))
        HomeRefreshButton(isRefreshing = isRefreshing, onRefresh = onRefresh)
    }
}

@Composable
private fun HomeRefreshButton(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = stringResource(R.string.home_refreshDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.home_refresh),
        onClick = onRefresh,
        modifier = modifier.semantics { contentDescription = description },
        enabled = !isRefreshing
    )
}

@Composable
private fun PartySpotlightCard(room: PartySummary, onOpen: () -> Unit) {
    val creator = room.createdByName.trim().ifEmpty {
        stringResource(R.string.party_unknownCreator)
    }
    val watching = stringResource(R.string.party_watchingFormat, room.seatCount)
    val startedBy = stringResource(R.string.party_startedByFormat, creator)
    val shape = RoundedCornerShape(MarinerRadius.large)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Text(
            text = stringResource(R.string.party_activeRoom),
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.Accent,
            modifier = Modifier.semantics { heading() }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PartyArtworkPlaceholder(
                modifier = Modifier.size(
                    width = MarinerSpacing.minTouchTarget * 1.5f,
                    height = MarinerSpacing.minTouchTarget * 2f
                ),
                posterUrl = room.posterUrl
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = room.itemTitle.trim().ifEmpty {
                        stringResource(R.string.detail_untitled)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.TextFoam
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PartyAvatar(name = creator, avatarKey = room.createdByAvatarKey)
                    Text(
                        text = startedBy,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PartyBadge(live = room.isLive)
                    Text(
                        text = watching,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun HomeCardSection(
    title: String,
    cards: List<HomeCard>,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        SectionTitle(text = title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
            items(cards) { card ->
                HomeCardView(
                    card = card,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}

@Composable
private fun RecentlyAddedRow(
    row: HomeLibraryRowUi,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
        Text(
            text = row.typeLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MarinerPalette.PortLight
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
            items(row.entries) { card ->
                HomeCardView(
                    card = card,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}

@Composable
private fun HomeCardView(
    card: HomeCard,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val noPosterDescription = stringResource(R.string.home_noPosterDescription)
    val seasonNumber = card.seasonNumber
    val episodeNumber = card.episodeNumber
    val episodeCount = card.episodeCount
    val metadata = when {
        seasonNumber != null && episodeNumber != null -> stringResource(
            R.string.home_seasonEpisode,
            seasonNumber,
            episodeNumber
        )
        episodeNumber != null -> stringResource(R.string.home_episode, episodeNumber)
        seasonNumber != null -> stringResource(R.string.home_season, seasonNumber)
        episodeCount != null -> stringResource(R.string.home_episodeCount, episodeCount)
        else -> null
    }
    val artworkDescription = if (card.hasArtwork) null else noPosterDescription
    val cardWidth = MarinerSpacing.minTouchTarget * 3
    val artworkHeight = MarinerSpacing.minTouchTarget * 4
    val handleClick: (() -> Unit)? = when (card.destination) {
        HomeCardDestination.Item -> ({ onOpenItem(card.id) })
        HomeCardDestination.Show -> ({ onOpenShow(card.id) })
        null -> null
    }
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Column(
        modifier = Modifier
            .width(cardWidth)
            .clip(shape)
            .then(
                if (handleClick != null) {
                    Modifier
                        .clickable(role = Role.Button, onClick = handleClick)
                        .semantics(mergeDescendants = true) {}
                } else {
                    Modifier
                }
            ),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(artworkHeight),
            shape = shape,
            color = MarinerPalette.MaritimeInner,
            border = BorderStroke(
                width = MarinerSpacing.xs / 2,
                color = MarinerPalette.OutlineVariant
            )
        ) {
            MarinerRemoteImage(
                path = card.posterPath ?: card.backdropPath,
                contentDescription = artworkDescription,
                rendition = MarinerImageRendition.Card,
                modifier = Modifier.fillMaxSize()
            )
        }
        card.progress?.let { progress ->
            val label = stringResource(
                R.string.home_progressPercentage,
                (progress.coerceIn(0f, 1f) * 100f).roundToInt()
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .semantics { contentDescription = label },
                color = MarinerPalette.PortLight,
                trackColor = MarinerPalette.SurfaceContainerHigh
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.PortLight
            )
        }
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
        card.subtitle?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        metadata?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}
