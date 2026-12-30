package blue.mariner.mariner.tv.home

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.tv.discovery.TvEntryKind
import kotlin.math.roundToInt

@Composable
internal fun TvHomeShelf(
    shelf: TvHomeShelf,
    hasStage: Boolean,
    metrics: TvHomeLayoutMetrics,
    canvasStart: Dp,
    canvasEnd: Dp,
    modifier: Modifier = Modifier,
    onContentHeightChanged: (Int) -> Unit,
    onHeadingMetrics: (Int, Int) -> Unit,
    focus: TvHomeFocus,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val listState = rememberLazyListState()
    var rowClip by remember(shelf.key) { mutableStateOf<TvHomeRowClip?>(null) }
    DisposableEffect(shelf.key, listState) {
        focus.state.rows[shelf.key] = listState
        onDispose { focus.state.rows.remove(shelf.key, listState) }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { onContentHeightChanged(it.height) },
        verticalArrangement = Arrangement.spacedBy(metrics.spacing.shelfHeaderGap)
    ) {
        Column(
            modifier = Modifier.padding(
                start = canvasStart + metrics.spacing.shelfHorizontalPadding,
                end = canvasEnd + metrics.spacing.shelfHorizontalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(metrics.spacing.shelfEyebrowGap)
        ) {
            shelf.row.eyebrow?.let { eyebrow ->
                Text(
                    text = eyebrow,
                    style = metrics.typography.chromeLabel,
                    color = MarinerPalette.PortLight
                )
            }
            Text(
                text = shelf.row.title,
                style = metrics.typography.shelfTitle.copy(fontWeight = FontWeight.Bold),
                color = MarinerPalette.OnSurface,
                modifier = Modifier
                    .testTag(tvHomeShelfTitleTag(shelf.key))
                    .onGloballyPositioned { coordinates ->
                        val parent = coordinates.parentLayoutCoordinates
                            ?: return@onGloballyPositioned
                        val offsetY =
                            coordinates.positionInRoot().y - parent.positionInRoot().y
                        onHeadingMetrics(offsetY.roundToInt(), coordinates.size.height)
                    }
                    .semantics { heading() }
            )
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides HomeRowBringIntoViewSpec) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = canvasStart, end = canvasEnd)
                    .onGloballyPositioned { coordinates ->
                        val leftPx = coordinates.positionInRoot().x.roundToInt()
                        val rightPx = leftPx + coordinates.size.width
                        val next = TvHomeRowClip(leftPx = leftPx, rightPx = rightPx)
                        if (rowClip != next) rowClip = next
                    },
                state = listState,
                contentPadding = PaddingValues(
                    start = metrics.spacing.shelfHorizontalPadding,
                    top = metrics.spacing.shelfRowVerticalPadding,
                    end = metrics.spacing.shelfHorizontalPadding,
                    bottom = metrics.spacing.shelfRowVerticalPadding
                ),
                horizontalArrangement = Arrangement.spacedBy(metrics.spacing.shelfCardGap)
            ) {
                items(
                    items = shelf.cards,
                    key = { entry -> entry.key }
                ) { entry ->
                    val target = TvHomeFocusTarget.Card(shelf.key, entry.key)
                    TvHomeCard(
                        card = entry.card,
                        hasStage = hasStage,
                        target = target,
                        width = metrics.spacing.shelfCardWidth,
                        titleStyle = metrics.typography.cardTitle,
                        horizontalClip = rowClip,
                        focus = focus,
                        onClick = {
                            when (entry.card.kind) {
                                TvEntryKind.Show -> onOpenShow(entry.card.id)
                                TvEntryKind.Item -> onOpenItem(entry.card.id)
                            }
                        }
                    )
                }
            }
        }
    }
}

internal fun tvHomeShelfTitleTag(shelfKey: String): String = "tv-home-shelf-title:$shelfKey"
