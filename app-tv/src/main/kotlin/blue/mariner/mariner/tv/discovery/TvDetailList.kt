package blue.mariner.mariner.tv.discovery

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusableSurface

/** Restore the same lazy rows before applying the saved item index and offset. */
@Composable
internal fun rememberOverviewOverflow(
    detailId: String,
    overview: String?,
    frame: TvDetailFrameMetrics
) = key(detailId, overview, frame, LocalDensity.current.fontScale, LocalDensity.current.density) {
    rememberSaveable { mutableStateOf(false) }
}

/** Keep the route-specific hero and actions ahead of a shared, lazy reading area. */
@Composable
internal fun TvDetailList(
    frame: TvDetailFrameMetrics,
    listState: LazyListState,
    detailId: String,
    overview: String?,
    metadata: List<TvMetadataUi>,
    cast: List<TvCreditUi>,
    crew: List<TvCreditUi>,
    creditsFocus: TvCreditFocus,
    content: LazyListScope.() -> Unit
) {
    val density = LocalDensity.current
    val spec = remember(frame.topChromeHeight, frame.verticalSafe, density) {
        TvDetailBringIntoViewSpec(
            topInsetPx = with(density) { frame.topChromeHeight.roundToPx() },
            bottomInsetPx = with(density) { frame.verticalSafe.roundToPx() }
        )
    }
    val placement = rememberSectionPlacement(detailId, frame)
    val viewportHeightPx = with(density) { frame.viewportHeight.toPx() }
    val metrics = frame.layout
    val minWidth = MarinerSpacing.minTouchTarget * 5 * density.fontScale.coerceAtLeast(1f)
    val columns = ((frame.contentWidth + metrics.rowGap) / (minWidth + metrics.rowGap))
        .toInt().coerceIn(1, 4)
    creditsFocus.Bind(cast, crew, columns)
    fun LazyListScope.credits(key: String, @StringRes label: Int, rows: List<TvCreditUi>) {
        if (rows.isEmpty()) return
        item(key = "$key-group-$detailId") {
            TvDetailSectionGroup(
                sectionKey = key,
                header = stringResource(label),
                frame = frame,
                placement = placement,
                listState = listState,
                viewportHeightPx = viewportHeightPx
            ) {
                CreditLine(key, rows, 0, columns, metrics, creditsFocus)
            }
        }
        items(
            count = (rows.size - 1) / columns,
            key = { index -> "$key:$index:${rows[(index + 1) * columns].id}" }
        ) { index ->
            TvDetailContentSlot(contentWidth = frame.contentWidth) {
                CreditLine(key, rows, (index + 1) * columns, columns, metrics, creditsFocus)
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag(TV_DETAIL_READING_TEST_TAG),
            state = listState,
            contentPadding = PaddingValues(bottom = frame.bottomSafe),
            verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
        ) {
            content()
            if (overview != null) {
                item(key = "overview") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailOverviewSection(
                            title = stringResource(R.string.tvDetail_overview),
                            overview = overview,
                            metrics = metrics
                        )
                    }
                }
            }
            if (metadata.isNotEmpty()) {
                item(key = "details") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = metrics.sectionGap)
                    ) {
                        TvDetailMetadataSection(
                            title = stringResource(R.string.tvDetail_details),
                            rows = metadata,
                            metrics = metrics
                        )
                    }
                }
            }
            credits("cast", R.string.tvDetail_cast, cast)
            credits("crew", R.string.tvDetail_crew, crew)
        }
    }
}

/** Keep all names reachable by vertical paging, including the final incomplete row. */
@Composable
private fun CreditLine(
    section: String,
    credits: List<TvCreditUi>,
    start: Int,
    columns: Int,
    metrics: TvDetailLayoutMetrics,
    focus: TvCreditFocus
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(metrics.rowGap)) {
        repeat(columns) { column ->
            val credit = credits.getOrNull(start + column)
            if (credit == null) {
                Spacer(Modifier.weight(1f))
            } else if (credit.personId != null && focus.open != null) {
                val key = "$section:${credit.personId}"
                TvFocusableSurface(
                    modifier = Modifier.weight(1f)
                        .focusRequester(focus.requester(key))
                        .onFocusChanged { focus.onFocus(key, it.isFocused) },
                    onClickLabel = stringResource(R.string.tvBrowse_openEntry, credit.name),
                    onClick = { focus.open.invoke(credit.personId) },
                    idleBorder = null
                ) {
                    TvDetailCreditRow(credit, metrics, Modifier.padding(MarinerSpacing.sm))
                }
            } else {
                TvDetailCreditRow(credit, metrics, Modifier.weight(1f))
            }
        }
    }
}

/**
 * Keeps focus and paging movement inside the 5% overscan safe frame below the
 * pinned Back control instead of the TV 30% pivot or raw viewport edge.
 */
internal class TvDetailBringIntoViewSpec(
    private val topInsetPx: Int,
    private val bottomInsetPx: Int
) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (
            !offset.isFinite() ||
            !size.isFinite() ||
            !containerSize.isFinite() ||
            size <= 0f ||
            containerSize <= 0f
        ) {
            return 0f
        }
        val safeStart = topInsetPx.toFloat()
        val safeEnd = (containerSize - bottomInsetPx).coerceAtLeast(safeStart)
        val startOverflow = safeStart - offset
        val endOverflow = offset + size - safeEnd
        return when {
            startOverflow > 0f && endOverflow > 0f -> 0f
            endOverflow > 0f -> endOverflow
            startOverflow > 0f -> -startOverflow
            else -> 0f
        }
    }
}
