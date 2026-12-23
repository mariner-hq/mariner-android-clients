package blue.mariner.mariner.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.party.PartyArtworkPlaceholder
import blue.mariner.mariner.party.PartyAvatar
import blue.mariner.mariner.party.PartyBadge

private data class HomeMediaRail(
    val key: String,
    val title: String,
    val cards: List<HomeCard> = emptyList(),
    val rows: List<HomeLibraryRowUi> = emptyList(),
    val wide: Boolean = false
)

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
    onStartParty: () -> Unit = {},
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {}
) {
    val content = state.content
    if (content.isEmpty &&
        content.libraries.isEmpty() &&
        partySpotlight == null &&
        partyInvite == null
    ) {
        EmptyHome(
            hasLibraries = content.hasLibraries,
            isRefreshing = state.isRefreshing,
            refreshError = state.refreshError,
            onRefresh = onRefresh,
            maintenanceNotice = maintenanceNotice,
            onDismissMaintenanceNotice = onDismissMaintenanceNotice,
            modifier = modifier
        )
        return
    }
    val continueTitle = stringResource(R.string.home_continueWatching)
    val featuredTitle = stringResource(R.string.home_featured)
    val upNextTitle = stringResource(R.string.home_upNext)
    val favoritesTitle = stringResource(R.string.home_favorites)
    val recentlyAddedTitle = stringResource(R.string.home_recentlyAdded)
    val rails = buildList {
        if (content.continueWatching.isNotEmpty()) {
            add(
                HomeMediaRail(
                    key = "continue",
                    title = continueTitle,
                    cards = content.continueWatching,
                    wide = true
                )
            )
        }
        if (content.featured.isNotEmpty()) {
            add(HomeMediaRail(key = "featured", title = featuredTitle, cards = content.featured))
        }
        if (content.upNext.isNotEmpty()) {
            add(HomeMediaRail(key = "upnext", title = upNextTitle, cards = content.upNext))
        }
        if (content.favorites.isNotEmpty()) {
            add(HomeMediaRail(key = "favorites", title = favoritesTitle, cards = content.favorites))
        }
        val recentRows = content.recentlyAdded.filter { it.entries.isNotEmpty() }
        if (recentRows.isNotEmpty()) {
            add(
                HomeMediaRail(
                    key = "recent",
                    title = recentlyAddedTitle,
                    rows = recentRows
                )
            )
        }
    }
    val primaryRail = rails.firstOrNull()
    val leadingMediaId = primaryRail?.let { rail ->
        rail.cards.firstOrNull()?.id ?: rail.rows.firstOrNull()?.entries?.firstOrNull()?.id
    }
    val inviteMatchesLeading = partyInvite?.itemId == leadingMediaId
    val hasInterposedContent = partySpotlight != null ||
        partyInvite != null ||
        content.libraries.isNotEmpty()
    val splitRecent = primaryRail?.takeIf { it.rows.isNotEmpty() && hasInterposedContent }
    val splitRecentRowKeys = splitRecent?.let { rail ->
        homeItemKeys("rail-${rail.key}-row", rail.rows.map { it.libraryId })
    }
    val remainingRails = if (primaryRail == null) emptyList() else rails.drop(1)
    val listState = rememberLazyListState()
    val hasFeedback = maintenanceNotice != null || state.isRefreshing || state.refreshError != null
    BoxWithConstraints(modifier = modifier) {
        val maxFeedbackHeight = maxHeight * 0.45f
        Column(modifier = Modifier.fillMaxSize()) {
            if (hasFeedback) {
                HomeFeedback(
                    isRefreshing = state.isRefreshing,
                    refreshError = state.refreshError,
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    onRefresh = onRefresh,
                    maxHeight = maxFeedbackHeight
                )
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val feedHeight = maxHeight
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("home-feed"),
                    contentPadding = PaddingValues(
                        start = MarinerSpacing.lg,
                        end = MarinerSpacing.lg,
                        top = MarinerSpacing.sm,
                        bottom = MarinerSpacing.xxl
                    ),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
                ) {
                    if (splitRecent != null && splitRecentRowKeys != null) {
                        item(key = "rail-${splitRecent.key}-title") {
                            SectionTitle(text = splitRecent.title)
                        }
                        item(key = splitRecentRowKeys[0]) {
                            HomeRecentlyAddedRow(
                                row = splitRecent.rows[0],
                                onOpenItem = onOpenItem,
                                onOpenShow = onOpenShow
                            )
                        }
                    } else {
                        primaryRail?.let { rail ->
                            homeMediaRailItems(
                                rail = rail,
                                viewportHeight = feedHeight,
                                onOpenItem = onOpenItem,
                                onOpenShow = onOpenShow
                            )
                        }
                    }
                    if (partySpotlight != null) {
                        item(key = "spotlight") {
                            PartySpotlightCard(
                                room = partySpotlight,
                                onOpen = { onOpenParty(partySpotlight.id) }
                            )
                        }
                    } else if (partyInvite != null) {
                        item(key = "invite") {
                            HomePartyInviteCard(
                                invite = partyInvite,
                                busy = partyInviteBusy,
                                errorMessage = partyInviteError,
                                onStartParty = onStartParty,
                                matchesLeadingMedia = inviteMatchesLeading
                            )
                        }
                    }
                    if (content.libraries.isNotEmpty()) {
                        item(key = "libraries") {
                            HomeLibrariesRail(
                                libraries = content.libraries,
                                onOpenLibrary = onOpenLibrary
                            )
                        }
                    }
                    if (splitRecent != null && splitRecentRowKeys != null) {
                        val trailingRows = splitRecent.rows.drop(1)
                        if (trailingRows.isNotEmpty()) {
                            item(key = "rail-${splitRecent.key}-title-rest") {
                                SectionTitle(text = splitRecent.title)
                            }
                            itemsIndexed(
                                items = trailingRows,
                                key = { index, _ -> splitRecentRowKeys[index + 1] }
                            ) { _, row ->
                                HomeRecentlyAddedRow(
                                    row = row,
                                    onOpenItem = onOpenItem,
                                    onOpenShow = onOpenShow
                                )
                            }
                        }
                    }
                    remainingRails.forEach { rail ->
                        homeMediaRailItems(
                            rail = rail,
                            viewportHeight = feedHeight,
                            onOpenItem = onOpenItem,
                            onOpenShow = onOpenShow
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHome(
    hasLibraries: Boolean,
    isRefreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    maintenanceNotice: String?,
    onDismissMaintenanceNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            maintenanceNotice?.let { notice ->
                MaintenanceNotice(
                    message = notice,
                    onDismiss = onDismissMaintenanceNotice
                )
            }
            MarinerMessage(
                title = stringResource(R.string.home_emptyTitle),
                message = stringResource(
                    if (hasLibraries) R.string.home_emptyNoItems else R.string.home_emptyNoLibraries
                )
            )
            refreshError?.let { message ->
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
            HomeRefreshButton(isRefreshing = isRefreshing, onRefresh = onRefresh)
            Spacer(modifier = Modifier.height(MarinerSpacing.xs))
        }
    }
}

@Composable
private fun HomeRefreshButton(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = stringResource(R.string.home_refreshDescription)
    MarinerPrimaryButton(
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
            .padding(vertical = MarinerSpacing.xs),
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
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = Modifier.semantics { heading() }
    )
}

private fun LazyListScope.homeMediaRailItems(
    rail: HomeMediaRail,
    viewportHeight: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    if (rail.rows.isEmpty()) {
        item(key = "rail-${rail.key}") {
            HomeMediaRailSection(
                rail = rail,
                viewportHeight = viewportHeight,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow
            )
        }
        return
    }
    val rowKeys = homeItemKeys("rail-${rail.key}-row", rail.rows.map { it.libraryId })
    item(key = "rail-${rail.key}-title") {
        SectionTitle(text = rail.title)
    }
    itemsIndexed(
        items = rail.rows,
        key = { index, _ -> rowKeys[index] }
    ) { _, row ->
        HomeRecentlyAddedRow(
            row = row,
            onOpenItem = onOpenItem,
            onOpenShow = onOpenShow
        )
    }
}

@Composable
private fun HomeMediaRailSection(
    rail: HomeMediaRail,
    viewportHeight: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val cardKeys = homeItemKeys("${rail.key}-card", rail.cards.map { it.id })
    val density = LocalDensity.current
    val sectionTitleHeight = with(density) {
        MaterialTheme.typography.titleLarge.lineHeight.toDp()
    }
    val cardTitleHeight = with(density) {
        MaterialTheme.typography.titleMedium.lineHeight.toDp()
    }
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        SectionTitle(text = rail.title)
        if (rail.wide) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cardWidth = wideRailCardWidth(
                    maxWidth = maxWidth,
                    viewportHeight = viewportHeight,
                    sectionTitleHeight = sectionTitleHeight,
                    cardTitleHeight = cardTitleHeight
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                    itemsIndexed(
                        items = rail.cards,
                        key = { index, _ -> cardKeys[index] }
                    ) { _, card ->
                        HomeWideCard(
                            card = card,
                            width = cardWidth,
                            onOpenItem = onOpenItem,
                            onOpenShow = onOpenShow
                        )
                    }
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                itemsIndexed(
                    items = rail.cards,
                    key = { index, _ -> cardKeys[index] }
                ) { _, card ->
                    HomePosterCard(
                        card = card,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow
                    )
                }
            }
        }
    }
}

private fun wideRailCardWidth(
    maxWidth: Dp,
    viewportHeight: Dp,
    sectionTitleHeight: Dp,
    cardTitleHeight: Dp
): Dp {
    val widthCap = minOf(maxWidth * 0.86f, MarinerSpacing.minTouchTarget * 7.5f)
    val reservedHeight = MarinerSpacing.sm + sectionTitleHeight + MarinerSpacing.sm +
        MarinerSpacing.sm + cardTitleHeight + MarinerSpacing.xs
    val heightCapDp = (viewportHeight - reservedHeight)
        .coerceAtLeast(MarinerSpacing.minTouchTarget * 2f)
    val heightCapWidth = heightCapDp * 16f / 9f
    return minOf(widthCap, heightCapWidth.coerceAtLeast(MarinerSpacing.minTouchTarget * 5f))
}
