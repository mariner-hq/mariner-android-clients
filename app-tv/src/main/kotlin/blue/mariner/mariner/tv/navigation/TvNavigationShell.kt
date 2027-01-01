package blue.mariner.mariner.tv.navigation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Home draws behind the rail; detail lists handle their own vertical overscan. */
internal enum class TvContentFrame { Bleed, FullHeight, Safe }

internal val TvDestination.contentFrame: TvContentFrame
    get() = when (this) {
        TvDestination.Home, is TvDestination.Playback -> TvContentFrame.Bleed
        TvDestination.Search,
        TvDestination.Browse,
        TvDestination.Account,
        is TvDestination.PersonDetail -> TvContentFrame.Safe
        is TvDestination.ItemDetail,
        is TvDestination.ShowDetail,
        is TvDestination.SeasonDetail -> TvContentFrame.FullHeight
    }

internal val LocalTvBleedInsets = staticCompositionLocalOf<PaddingValues?> { null }

/**
 * Remote-first TV shell that keeps a persistent compact rail beside content and
 * overlays its focused expansion so the content bounds never jump.
 */
@Composable
internal fun TvNavigationShell(
    selected: TvPrimaryDestination,
    showRail: Boolean,
    onSelectTab: (TvPrimaryDestination) -> Unit,
    modifier: Modifier = Modifier,
    focusState: TvNavigationFocusState? = null,
    contentFrame: TvContentFrame = TvContentFrame.FullHeight,
    content: @Composable () -> Unit
) {
    val rememberedFocusState = remember { TvNavigationFocusState() }
    val activeFocusState = focusState ?: rememberedFocusState
    if (!showRail) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
        }
        return
    }
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val focusManager = LocalFocusManager.current
    val focusRequesters = remember {
        TvPrimaryDestination.entries.associateWith { FocusRequester() }
    }
    val contentEntryFocus = remember { FocusRequester() }
    val reducedMotion = MarinerMotion.LocalReducedMotion.current
    val railExpanded = activeFocusState.railFocusedItem != null
    val scrimAlpha by animateFloatAsState(
        targetValue = if (railExpanded) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(TV_RAIL_MOTION_MILLIS),
        label = "tv-navigation-rail-scrim"
    )
    var awaitingInitialRailFocus by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        focusRequesters[selected]?.requestFocus()
    }
    CompositionLocalProvider(
        LocalTvNavigationFocusScope provides TvNavigationFocusScope(
            state = activeFocusState,
            selected = selected,
            requestRailFocusAction = {
                activeFocusState.clearPendingContentRestore()
                focusRequesters[selected]?.requestFocus()
            }
        )
    ) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .consumeWindowInsets(WindowInsets.safeDrawing)
        ) {
            val density = LocalDensity.current
            val safeDrawing = WindowInsets.safeDrawing
            val overscanHorizontal =
                maxWidth * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
            val overscanVertical =
                maxHeight * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
            val systemLeft = with(density) {
                safeDrawing.getLeft(density, layoutDirection).toDp()
            }
            val systemRight = with(density) {
                safeDrawing.getRight(density, layoutDirection).toDp()
            }
            val systemTop = with(density) { safeDrawing.getTop(density).toDp() }
            val systemBottom = with(density) { safeDrawing.getBottom(density).toDp() }
            val safeLeft = maxOf(overscanHorizontal, systemLeft)
            val safeRight = maxOf(overscanHorizontal, systemRight)
            val safeTop = maxOf(overscanVertical, systemTop)
            val safeBottom = maxOf(overscanVertical, systemBottom)
            val safeStart = if (isRtl) safeRight else safeLeft
            val safeEnd = if (isRtl) safeLeft else safeRight
            val railContentWidth by animateDpAsState(
                targetValue = if (railExpanded) {
                    MarinerSpacing.tvNavigationRailExpandedWidth
                } else {
                    MarinerSpacing.tvNavigationRailWidth
                },
                animationSpec = if (reducedMotion) {
                    snap()
                } else {
                    tween(durationMillis = TV_RAIL_MOTION_MILLIS)
                },
                label = "tv-navigation-rail-backdrop-width"
            )
            val backdropOpaqueExtent = safeStart + railContentWidth
            val compactFeather = MarinerSpacing.sm
            val expandedFeather = MarinerSpacing.minTouchTarget * 2
            val backdropFeather = compactFeather +
                (expandedFeather - compactFeather) * scrimAlpha
            val backdropWidth = minOf(backdropOpaqueExtent + backdropFeather, maxWidth)
            val backdropOpaqueFraction = if (backdropWidth.value > 0f) {
                (backdropOpaqueExtent.value / backdropWidth.value).coerceIn(0f, 1f)
            } else {
                1f
            }
            val collapsedAlpha = if (contentFrame == TvContentFrame.Bleed) 0.2f else 0.75f
            val backdropAlpha = collapsedAlpha + (1f - collapsedAlpha) * scrimAlpha
            val backdropStopsLtr = arrayOf(
                0f to MarinerPalette.Background.copy(alpha = backdropAlpha),
                backdropOpaqueFraction to MarinerPalette.Background.copy(alpha = backdropAlpha),
                1f to MarinerPalette.Background.copy(alpha = 0f)
            )
            val backdropStops = if (isRtl) {
                backdropStopsLtr.map { (location, color) ->
                    (1f - location) to color
                }.sortedBy { it.first }.toTypedArray()
            } else {
                backdropStopsLtr
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onKeyEvent { event ->
                        handleShellDirectionKey(
                            event = event,
                            isRtl = isRtl,
                            selected = selected,
                            focusState = activeFocusState,
                            focusRequesters = focusRequesters,
                            contentEntryFocus = contentEntryFocus,
                            focusManager = focusManager
                        )
                    }
            ) {
                val fullHeight = contentFrame == TvContentFrame.FullHeight
                val contentInsets = PaddingValues(
                    start = safeStart + MarinerSpacing.tvNavigationRailWidth,
                    top = if (fullHeight) systemTop else safeTop,
                    end = safeEnd,
                    bottom = if (fullHeight) systemBottom else safeBottom
                )
                val bleed = contentFrame == TvContentFrame.Bleed
                val contentModifier = if (bleed) Modifier else Modifier.padding(contentInsets)
                // A remounted detail may request its loading action while the rail owns focus.
                val detailScope = if (fullHeight) LocalTvNavigationFocusScope.current else null
                Box(
                    modifier = Modifier.fillMaxSize().then(
                        contentModifier
                    ).focusRequester(contentEntryFocus).onFocusChanged {
                        if (it.hasFocus) activeFocusState.clearPendingContentRestore()
                    }.discoveryFocusGroup(detailScope)
                ) {
                    CompositionLocalProvider(
                        LocalTvBleedInsets provides contentInsets.takeIf { bleed },
                        content = content
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(RAIL_SCRIM_TEST_TAG)
                        .graphicsLayer { alpha = scrimAlpha }
                        .background(MaterialTheme.colorScheme.scrim)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(backdropWidth)
                        .fillMaxHeight()
                        .testTag(RAIL_BACKDROP_TEST_TAG)
                        .background(
                            Brush.horizontalGradient(colorStops = backdropStops)
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = safeStart,
                            top = safeTop,
                            end = safeEnd,
                            bottom = safeBottom
                        )
                ) {
                    TvNavigationRail(
                        selected = selected,
                        onSelect = { destination ->
                            if (destination != selected) {
                                activeFocusState.clearDeliberateFocus()
                                activeFocusState.clearPendingContentRestore()
                            }
                            onSelectTab(destination)
                        },
                        focusRequesters = focusRequesters,
                        onFocusedItemChange = { destination ->
                            val deliberate = if (destination == null) {
                                false
                            } else if (awaitingInitialRailFocus) {
                                awaitingInitialRailFocus = false
                                false
                            } else {
                                true
                            }
                            activeFocusState.onRailFocusChanged(destination, deliberate, selected)
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

private fun handleShellDirectionKey(
    event: KeyEvent,
    isRtl: Boolean,
    selected: TvPrimaryDestination,
    focusState: TvNavigationFocusState,
    focusRequesters: Map<TvPrimaryDestination, FocusRequester>,
    contentEntryFocus: FocusRequester,
    focusManager: FocusManager
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val railFocusedItem = focusState.railFocusedItem
    if (railFocusedItem != null) {
        when (event.key) {
            Key.DirectionUp, Key.DirectionDown -> {
                focusState.clearPendingContentRestore()
                val items = TvPrimaryDestination.entries
                val current = items.indexOf(railFocusedItem)
                val delta = if (event.key == Key.DirectionDown) 1 else -1
                val next = (current + delta).coerceIn(0, items.lastIndex)
                if (next != current) focusRequesters[items[next]]?.requestFocus()
                return true
            }
            if (isRtl) Key.DirectionLeft else Key.DirectionRight -> {
                focusState.clearDeliberateFocus()
                if (focusState.requestContentFocus()) return true
                val moved = focusManager.moveFocus(
                    if (isRtl) FocusDirection.Left else FocusDirection.Right
                )
                if (!moved) contentEntryFocus.requestFocus()
                return true
            }
            else -> return false
        }
    }
    val towardRail = if (isRtl) Key.DirectionRight else Key.DirectionLeft
    if (event.key == towardRail) {
        focusState.clearPendingContentRestore()
        focusRequesters[selected]?.requestFocus()
        return true
    }
    return false
}
