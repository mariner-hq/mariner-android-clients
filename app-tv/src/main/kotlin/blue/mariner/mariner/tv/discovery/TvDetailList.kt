package blue.mariner.mariner.tv.discovery

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.tv.R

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
    content: LazyListScope.() -> Unit
) {
    val density = LocalDensity.current
    val spec = remember(frame.topChromeHeight, frame.verticalSafe, density) {
        TvDetailBringIntoViewSpec(
            topInsetPx = with(density) { frame.topChromeHeight.roundToPx() },
            bottomInsetPx = with(density) { frame.verticalSafe.roundToPx() }
        )
    }
    val placement = remember(detailId) { TvDetailSectionPlacement() }
    val viewportHeightPx = with(density) { frame.viewportHeight.toPx() }
    val metrics = frame.layout
    fun LazyListScope.credits(key: String, @StringRes label: Int, rows: List<TvCreditUi>) {
        val first = rows.firstOrNull() ?: return
        item(key = "$key-group-$detailId") {
            TvDetailSectionGroup(
                sectionKey = key,
                header = stringResource(label),
                firstCredit = first,
                frame = frame,
                placement = placement,
                listState = listState,
                viewportHeightPx = viewportHeightPx
            )
        }
        items(
            count = rows.size - 1,
            key = { index -> "$key:${index + 1}:${rows[index + 1].id}" }
        ) { index ->
            TvDetailContentSlot(contentWidth = frame.contentWidth) {
                TvDetailCreditRow(credit = rows[index + 1], metrics = metrics)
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
