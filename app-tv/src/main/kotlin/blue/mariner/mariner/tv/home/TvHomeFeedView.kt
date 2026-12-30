package blue.mariner.mariner.tv.home

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.discovery.TvEntryKind

@Composable
internal fun TvHomeFeed(
    state: TvHomeState.Loaded,
    displayName: String,
    focusTracker: TvHomeFocusTracker,
    metrics: TvHomeLayoutMetrics,
    canvasInsets: TvHomeCanvasInsets,
    viewportWidth: Dp,
    viewportHeight: Dp,
    lowerShelfSpacingPx: Int,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit
) {
    val spotlight = state.content.spotlight
    val shelves = remember(state.content.rows) { buildTvHomeShelves(state.content.rows) }
    val listState = rememberLazyListState()
    val shelfContentHeights = remember(shelves) { mutableStateMapOf<String, Int>() }
    val density = LocalDensity.current
    val lowerShelfSpacing = with(density) { lowerShelfSpacingPx.toDp() }
    val existingBottomInset =
        viewportHeight * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION +
            metrics.spacing.feedVerticalPadding
    val finalLowerShelf = shelves.takeIf { it.size > 1 }?.lastOrNull()
    val finalLowerShelfContentHeightPx = finalLowerShelf?.let { shelf ->
        shelfContentHeights[shelf.key] ?: shelfContentHeights.values.minOrNull()
    } ?: 0
    val landingBottomInsetPx = tvHomeShelfLandingBottomInsetPx(
        containerSizePx = with(density) { viewportHeight.toPx() },
        shelfContentHeightPx = finalLowerShelfContentHeightPx,
        existingBottomInsetPx = with(density) { existingBottomInset.toPx() }
    )
    val landingBottomInset = with(density) { landingBottomInsetPx.toDp() }
    val preludeCount = if (state.refreshError != null) 2 else 1
    fun baseShelfTopSpacing(index: Int): Dp = when {
        index != 0 -> lowerShelfSpacing
        state.refreshError != null -> metrics.spacing.shelfEyebrowGap
        else -> metrics.spacing.heroShelfSpacing
    }
    val shelfPlacement = rememberTvShelfPlacement(
        shelves = shelves,
        listState = listState,
        preludeCount = preludeCount,
        baseTopSpacing = ::baseShelfTopSpacing,
        refreshError = state.refreshError,
        metrics = metrics,
        lowerShelfSpacingPx = lowerShelfSpacingPx,
        viewportHeight = viewportHeight
    )
    val columnBringIntoViewSpec = remember { HomeColumnBringIntoViewSpec() }

    val topPadding = if (canvasInsets.bleed) 0.dp else metrics.spacing.feedVerticalPadding
    val focus = rememberTvHomeFocus(
        shelves = shelves,
        spotlight = spotlight,
        focusTracker = focusTracker,
        listState = listState,
        preludeCount = preludeCount,
        columnBringIntoViewSpec = columnBringIntoViewSpec
    ) { itemIndex, shelfIndex ->
        landTvHomeShelf(
            listState = listState,
            itemIndex = itemIndex,
            shelfIndex = shelfIndex,
            shelfExtraPx = if (shelfIndex > 0) {
                shelfPlacement.topExtraPx(shelves[shelfIndex].key)
            } else {
                0
            },
            lowerShelfSpacingPx = lowerShelfSpacingPx,
            contentPaddingTopPx = with(density) { topPadding.roundToPx().toFloat() }
        )
    }

    val outerStart = canvasInsets.contentStart
    val outerEnd = canvasInsets.contentEnd
    val topContentInset = if (canvasInsets.bleed && spotlight == null) {
        canvasInsets.top + metrics.spacing.feedVerticalPadding
    } else {
        0.dp
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides columnBringIntoViewSpec) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                top = topPadding,
                bottom = landingBottomInset
            ),
            verticalArrangement = Arrangement.Top
        ) {
            if (spotlight != null) {
                item(key = HERO_ITEM_KEY) {
                    val target = focus.state.focusedCard
                    val preview = shelves.firstOrNull()?.takeIf { it.key == target?.shelfKey }
                        ?.cards?.firstOrNull { it.key == target?.cardKey }?.card
                    TvHomeHero(
                        spotlight = spotlight,
                        preview = preview,
                        metrics = metrics,
                        displayName = displayName,
                        isRefreshing = state.isRefreshing,
                        canvas = canvasInsets,
                        viewportWidth = viewportWidth,
                        viewportHeight = viewportHeight,
                        onRefresh = onRefresh,
                        onPlay = { onPlay(spotlight.id, spotlight.title) },
                        onDetails = {
                            when (spotlight.kind) {
                                TvEntryKind.Show -> onOpenShow(spotlight.id)
                                TvEntryKind.Item -> onOpenItem(spotlight.id)
                            }
                        },
                        focus = focus
                    )
                }
            } else {
                item(key = CONTROLS_ITEM_KEY) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = outerStart + metrics.spacing.shelfHorizontalPadding,
                                end = outerEnd + metrics.spacing.shelfHorizontalPadding,
                                top = topContentInset
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(
                            metrics.spacing.heroTextGap
                        )
                    ) {
                        TvHomeRefreshAction(
                            text = stringResource(R.string.tvCommon_refresh),
                            onClick = onRefresh,
                            isRefreshing = state.isRefreshing,
                            modifier = focus.refreshModifier
                        )
                        if (state.isRefreshing) {
                            Text(
                                text = stringResource(R.string.tvCommon_loadingAccessibility),
                                style = metrics.typography.chromeLabel,
                                color = MarinerPalette.PortLight,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        }
                    }
                }
            }
            state.refreshError?.let { message ->
                item(key = NOTICE_ITEM_KEY) {
                    TvNoticeBanner(
                        message = message,
                        accent = MarinerPalette.Error,
                        modifier = Modifier.padding(
                            start = outerStart + metrics.spacing.shelfHorizontalPadding,
                            end = outerEnd + metrics.spacing.shelfHorizontalPadding,
                            top = MarinerSpacing.xs,
                            bottom = MarinerSpacing.xs
                        )
                    )
                }
            }
            itemsIndexed(
                items = shelves,
                key = { _, shelf -> SHELF_ITEM_KEY_PREFIX + shelf.key }
            ) { index, shelf ->
                val extraPx = shelfPlacement.topExtraPx(shelf.key)
                val topSpacing = baseShelfTopSpacing(index) +
                    with(density) { extraPx.toDp() }
                TvHomeShelf(
                    shelf = shelf,
                    hasStage = index == 0 && spotlight != null,
                    metrics = metrics,
                    canvasStart = outerStart,
                    canvasEnd = outerEnd,
                    modifier = Modifier.padding(top = topSpacing),
                    onContentHeightChanged = { height ->
                        if (height > 0 && shelfContentHeights[shelf.key] != height) {
                            shelfContentHeights[shelf.key] = height
                        }
                    },
                    onHeadingMetrics = { top, height ->
                        shelfPlacement.onHeadingMetrics(shelf.key, top, height)
                    },
                    focus = focus,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}

private const val HERO_ITEM_KEY = "home-hero"
private const val CONTROLS_ITEM_KEY = "home-controls"
private const val NOTICE_ITEM_KEY = "home-refresh-notice"
private const val SHELF_ITEM_KEY_PREFIX = "home-shelf:"
