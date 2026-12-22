package blue.mariner.mariner.tv.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.TvTopBar
import blue.mariner.mariner.tv.discovery.TvEntryKind

@Composable
fun TvHomeRoute(
    onOpenBrowse: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: TvHomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TvHomeScreen(
        state = state,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onOpenBrowse = onOpenBrowse,
        onOpenSearch = onOpenSearch,
        onOpenAccount = onOpenAccount,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun TvHomeScreen(
    state: TvHomeUiState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val browseFocus = remember { FocusRequester() }
    LaunchedEffect(state.state) {
        if (state.state == TvHomeState.Loading) {
            browseFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(title = stringResource(R.string.tvShell_home)) {
            TvActionButton(
                text = stringResource(R.string.tvShell_libraries),
                onClick = onOpenBrowse,
                modifier = Modifier.focusRequester(browseFocus),
                primary = false
            )
            TvActionButton(
                text = stringResource(R.string.tvShell_search),
                onClick = onOpenSearch,
                primary = false
            )
            TvActionButton(
                text = stringResource(R.string.tvShell_account),
                onClick = onOpenAccount,
                primary = false
            )
        }
        if (state.displayName.isNotBlank()) {
            Text(
                text = stringResource(R.string.tvShell_signedInAs, state.displayName),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = MarinerSpacing.lg,
                    vertical = MarinerSpacing.xs
                )
            )
        }
        when (val contentState = state.state) {
            TvHomeState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvHome_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvHomeState.Error -> TvErrorState(
                title = stringResource(R.string.tvHome_couldNotLoad),
                message = contentState.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvHomeState.Loaded -> TvHomeLoaded(
                state = contentState,
                onRefresh = onRefresh,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun TvHomeLoaded(
    state: TvHomeState.Loaded,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.content.isEmpty) {
        Column(
            modifier = modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            state.refreshError?.let { message ->
                TvNoticeBanner(
                    message = message,
                    accent = MarinerPalette.Error,
                    modifier = Modifier.padding(bottom = MarinerSpacing.md)
                )
            }
            TvEmptyState(
                title = stringResource(R.string.tvHome_emptyTitle),
                message = stringResource(
                    if (state.content.hasLibraries) {
                        R.string.tvHome_emptyNoItems
                    } else {
                        R.string.tvHome_emptyMessage
                    }
                ),
                actionText = stringResource(R.string.tvCommon_refresh),
                onAction = onRefresh
            )
        }
        return
    }
    val cardRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var lastFocusedCardKey by rememberSaveable { mutableStateOf<String?>(null) }
    val activeCardKeys = state.content.rows.flatMap { row ->
        row.cards.map { card -> "${row.key}:${card.id}" }
    }
    val firstCardKey = activeCardKeys.firstOrNull()
    LaunchedEffect(state.content) {
        cardRequesters.keys.retainAll(activeCardKeys.toSet())
        val preferred = lastFocusedCardKey?.takeIf { it in activeCardKeys }
        val targetKey = preferred ?: firstCardKey
        targetKey?.let(cardRequesters::get)?.requestFocus()
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = MarinerSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (state.isRefreshing) {
                Text(
                    text = stringResource(R.string.tvCommon_loadingAccessibility),
                    style = MaterialTheme.typography.labelLarge,
                    color = MarinerPalette.PortLight
                )
            }
            TvActionButton(
                text = stringResource(R.string.tvCommon_refresh),
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                primary = false
            )
        }
        state.refreshError?.let { message ->
            TvNoticeBanner(
                message = message,
                accent = MarinerPalette.Error,
                modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
            )
        }
        state.content.rows.forEach { row ->
            TvHomeRow(
                row = row,
                cardRequesters = cardRequesters,
                onCardFocused = { key -> lastFocusedCardKey = key },
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow
            )
        }
    }
}

@Composable
private fun TvHomeRow(
    row: TvHomeRowUi,
    cardRequesters: MutableMap<String, FocusRequester>,
    onCardFocused: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    if (row.cards.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            row.eyebrow?.let { eyebrow ->
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.PortLight
                )
            }
            MarinerSectionHeader(title = row.title)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            row.cards.forEach { card ->
                val cardKey = "${row.key}:${card.id}"
                val requester = remember(cardKey) { FocusRequester() }
                SideEffect { cardRequesters[cardKey] = requester }
                HomeCard(
                    card = card,
                    modifier = Modifier
                        .focusRequester(requester)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) onCardFocused(cardKey)
                        },
                    onClick = {
                        when (card.kind) {
                            TvEntryKind.Show -> onOpenShow(card.id)
                            TvEntryKind.Item -> onOpenItem(card.id)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeCard(card: TvHomeCardUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val progress = card.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier.width(MarinerSpacing.minTouchTarget * 4),
        onClickLabel = stringResource(R.string.tvHome_openCard, card.title),
        scaleOnFocus = true
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                shape = RoundedCornerShape(MarinerRadius.small),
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
                        contentDescription = if (card.hasArtwork) null else noArtwork
                    )
                }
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
            card.metadata?.let { metadata ->
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.TextMuted
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                        },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
    }
}
