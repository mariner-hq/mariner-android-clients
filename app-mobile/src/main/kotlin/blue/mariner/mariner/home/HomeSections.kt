package blue.mariner.mariner.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartySummary

@Composable
internal fun HomeLoaded(
    state: HomeState.Loaded,
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    onOpenLibrary: (HomeLibraryUi) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    partySpotlight: PartySummary? = null,
    onOpenParty: (String) -> Unit = {},
    partyInvite: HomeTogetherInvite? = null,
    partyInviteBusy: Boolean = false,
    partyInviteError: String? = null,
    onStartParty: () -> Unit = {},
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    listState: LazyListState
) {
    val content = state.content
    val density = LocalDensity.current
    val safeTop = with(density) {
        WindowInsets.safeDrawing.getTop(this).toDp()
    }
    if (content.isEmpty &&
        content.libraries.isEmpty() &&
        partySpotlight == null &&
        partyInvite == null
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = MarinerSpacing.maxContentWidth)
                    .fillMaxWidth()
                    .fillMaxHeight()
            ) {
                HomeMasthead(
                    refreshEnabled = refreshEnabled,
                    onRefresh = onRefresh
                )
                EmptyHome(
                    hasLibraries = content.hasLibraries,
                    refreshError = state.refreshError,
                    onRefresh = onRefresh,
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
        return
    }
    val spotlight = HomeSpotlightSelection.select(content)
    val remaining = HomeSpotlightSelection.remaining(content, spotlight)
    val continueTitle = stringResource(R.string.home_continueWatching)
    val featuredTitle = if (spotlight?.source == HomeSpotlightSource.Featured &&
        remaining.featured.isNotEmpty()
    ) {
        stringResource(R.string.home_moreToDiscover)
    } else {
        stringResource(R.string.home_featured)
    }
    val upNextTitle = stringResource(R.string.home_upNext)
    val favoritesTitle = stringResource(R.string.home_favorites)
    val recentlyAddedTitle = stringResource(R.string.home_recentlyAdded)
    val rails = buildList {
        if (remaining.continueWatching.isNotEmpty()) {
            add(
                HomeMediaRail(
                    key = "continue",
                    title = continueTitle,
                    cards = remaining.continueWatching,
                    wide = true
                )
            )
        }
        if (remaining.featured.isNotEmpty()) {
            add(
                HomeMediaRail(
                    key = "featured",
                    title = featuredTitle,
                    cards = remaining.featured
                )
            )
        }
        if (remaining.upNext.isNotEmpty()) {
            add(
                HomeMediaRail(
                    key = "upnext",
                    title = upNextTitle,
                    cards = remaining.upNext,
                    wide = true
                )
            )
        }
        if (content.favorites.isNotEmpty()) {
            add(
                HomeMediaRail(
                    key = "favorites",
                    title = favoritesTitle,
                    cards = content.favorites
                )
            )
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
    val leadingMediaId = spotlight?.card?.id ?: primaryRail?.let { rail ->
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
    val hasFeedback = maintenanceNotice != null || state.isRefreshing || state.refreshError != null
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
    ) {
        val maxFeedbackHeight = maxHeight * 0.45f
        Column(modifier = Modifier.fillMaxSize()) {
            if (hasFeedback) {
                HomeFeedback(
                    isRefreshing = state.isRefreshing,
                    refreshError = state.refreshError,
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                    onRefresh = onRefresh,
                    maxHeight = maxFeedbackHeight,
                    modifier = Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
                    )
                )
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val feedHeight = maxHeight
                val feedWidth = maxWidth
                val topInset = if (hasFeedback) 0.dp else safeTop
                val metricsHeight = (feedHeight - topInset).coerceAtLeast(0.dp)
                val horizontalPadding = HomeLayoutMetrics.horizontalPadding(feedWidth)
                val posterWidth = HomeLayoutMetrics.posterWidth(feedWidth)
                val coverWidth = HomeLayoutMetrics.libraryCoverWidth(feedWidth)
                Column(modifier = Modifier.fillMaxSize()) {
                    if (spotlight == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = topInset),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            HomeMasthead(
                                refreshEnabled = refreshEnabled,
                                onRefresh = onRefresh,
                                horizontalPadding = horizontalPadding,
                                modifier = Modifier
                                    .widthIn(max = MarinerSpacing.maxContentWidth)
                                    .fillMaxWidth()
                            )
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("home-feed"),
                        contentPadding = PaddingValues(
                            top = if (spotlight == null) MarinerSpacing.sm else 0.dp,
                            bottom = MarinerSpacing.xxl
                        ),
                        verticalArrangement = Arrangement.spacedBy(
                            HomeLayoutMetrics.sectionSpacing
                        )
                    ) {
                        spotlight?.let { lead ->
                            item(key = "spotlight") {
                                HomeSpotlightCard(
                                    spotlight = lead,
                                    viewportWidth = feedWidth,
                                    viewportHeight = metricsHeight,
                                    refreshEnabled = refreshEnabled,
                                    onRefresh = onRefresh,
                                    onOpenItem = onOpenItem,
                                    onOpenShow = onOpenShow,
                                    onPlay = onPlay,
                                    topInset = topInset
                                )
                            }
                        }
                        if (splitRecent != null && splitRecentRowKeys != null) {
                            item(key = "rail-${splitRecent.key}-title") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    SectionTitle(text = splitRecent.title)
                                }
                            }
                            item(key = splitRecentRowKeys[0]) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    HomeRecentlyAddedRow(
                                        row = splitRecent.rows[0],
                                        posterWidth = posterWidth,
                                        onOpenItem = onOpenItem,
                                        onOpenShow = onOpenShow
                                    )
                                }
                            }
                        } else {
                            primaryRail?.let { rail ->
                                homeMediaRailItems(
                                    rail = rail,
                                    posterWidth = posterWidth,
                                    horizontalPadding = horizontalPadding,
                                    onOpenItem = onOpenItem,
                                    onOpenShow = onOpenShow,
                                    onPlay = onPlay
                                )
                            }
                        }
                        if (partySpotlight != null) {
                            item(key = "spotlight-party") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = MarinerSpacing.maxContentWidth)
                                            .fillMaxWidth()
                                    ) {
                                        PartySpotlightCard(
                                            room = partySpotlight,
                                            onOpen = { onOpenParty(partySpotlight.id) }
                                        )
                                    }
                                }
                            }
                        } else if (partyInvite != null) {
                            item(key = "invite") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = MarinerSpacing.maxContentWidth)
                                            .fillMaxWidth()
                                    ) {
                                        HomePartyInviteCard(
                                            invite = partyInvite,
                                            busy = partyInviteBusy,
                                            errorMessage = partyInviteError,
                                            onStartParty = onStartParty,
                                            matchesLeadingMedia = inviteMatchesLeading
                                        )
                                    }
                                }
                            }
                        }
                        if (content.isEmpty) {
                            item(key = "empty-guidance") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    HomeEmptyGuidance(
                                        hasLibraries = content.hasLibraries
                                    )
                                }
                            }
                        }
                        if (content.libraries.isNotEmpty()) {
                            item(key = "libraries") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    HomeLibrariesRail(
                                        libraries = content.libraries,
                                        coverWidth = coverWidth,
                                        onOpenLibrary = onOpenLibrary
                                    )
                                }
                            }
                        }
                        if (splitRecent != null && splitRecentRowKeys != null) {
                            val trailingRows = splitRecent.rows.drop(1)
                            if (trailingRows.isNotEmpty()) {
                                item(key = "rail-${splitRecent.key}-title-rest") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalPadding)
                                    ) {
                                        SectionTitle(text = splitRecent.title)
                                    }
                                }
                                itemsIndexed(
                                    items = trailingRows,
                                    key = { index, _ -> splitRecentRowKeys[index + 1] }
                                ) { _, row ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalPadding)
                                    ) {
                                        HomeRecentlyAddedRow(
                                            row = row,
                                            posterWidth = posterWidth,
                                            onOpenItem = onOpenItem,
                                            onOpenShow = onOpenShow
                                        )
                                    }
                                }
                            }
                        }
                        remainingRails.forEach { rail ->
                            homeMediaRailItems(
                                rail = rail,
                                posterWidth = posterWidth,
                                horizontalPadding = horizontalPadding,
                                onOpenItem = onOpenItem,
                                onOpenShow = onOpenShow,
                                onPlay = onPlay
                            )
                        }
                    }
                }
            }
        }
        HomeStatusScrim(listState, safeTop, spotlight != null)
    }
}

@Composable
private fun HomeEmptyGuidance(hasLibraries: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .widthIn(max = MarinerSpacing.maxContentWidth)
            .fillMaxWidth()
            .testTag("home-empty-guidance"),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = stringResource(R.string.home_noHighlightsTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            Text(
                text = stringResource(
                    if (hasLibraries) {
                        R.string.home_noHighlightsMessage
                    } else {
                        R.string.home_emptyNoLibraries
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyHome(
    hasLibraries: Boolean,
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
            Spacer(modifier = Modifier.height(MarinerSpacing.xs))
        }
    }
}
