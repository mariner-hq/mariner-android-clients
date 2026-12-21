package blue.mariner.mariner.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import kotlin.math.roundToInt

@Composable
fun HomeRoute(onSignOut: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        onSignOut = onSignOut,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onSignOut: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        HomeHeader(displayName = state.displayName, onSignOut = onSignOut)
        when (val contentState = state.state) {
            HomeState.Loading -> HomeLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is HomeState.Error -> HomeError(
                message = contentState.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is HomeState.Loaded -> HomeLoaded(
                state = contentState,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun HomeHeader(displayName: String, onSignOut: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam,
                modifier = Modifier.semantics { heading() }
            )
            if (displayName.isNotBlank()) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        MarinerSecondaryButton(
            text = stringResource(R.string.common_signOut),
            onClick = onSignOut
        )
    }
}

@Composable
private fun HomeLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.home_loadingAccessibility))
        Text(
            text = stringResource(R.string.home_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HomeError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.home_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun HomeLoaded(
    state: HomeState.Loaded,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.content.isEmpty) {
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
        if (state.content.featured.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_featured),
                    cards = state.content.featured
                )
            }
        }
        if (state.content.continueWatching.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_continueWatching),
                    cards = state.content.continueWatching
                )
            }
        }
        if (state.content.upNext.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_upNext),
                    cards = state.content.upNext
                )
            }
        }
        if (state.content.favorites.isNotEmpty()) {
            item {
                HomeCardSection(
                    title = stringResource(R.string.home_favorites),
                    cards = state.content.favorites
                )
            }
        }
        if (state.content.recentlyAdded.isNotEmpty()) {
            item {
                SectionTitle(text = stringResource(R.string.home_recentlyAdded))
            }
            items(state.content.recentlyAdded) { row ->
                RecentlyAddedRow(row = row)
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
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun HomeCardSection(title: String, cards: List<HomeCard>) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        SectionTitle(text = title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
            items(cards) { card ->
                HomeCardView(card = card)
            }
        }
    }
}

@Composable
private fun RecentlyAddedRow(row: HomeLibraryRowUi) {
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
                HomeCardView(card = card)
            }
        }
    }
}

@Composable
private fun HomeCardView(card: HomeCard) {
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
    Column(
        modifier = Modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(artworkHeight),
            shape = RoundedCornerShape(MarinerRadius.medium),
            color = MarinerPalette.MaritimeInner,
            border = BorderStroke(
                width = MarinerSpacing.xs / 2,
                color = MarinerPalette.OutlineVariant
            )
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                PortLightMark(
                    modifier = Modifier.size(MarinerSpacing.minTouchTarget),
                    contentDescription = artworkDescription
                )
            }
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
