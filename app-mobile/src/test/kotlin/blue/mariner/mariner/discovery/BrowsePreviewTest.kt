package blue.mariner.mariner.discovery

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.visual.assertRegionPopulated
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class BrowsePreviewTest : BrowsePreviewFixture() {
    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders populated phone portrait browse full shell preview`() {
        capture("browse_phone_portrait_populated.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h800dp")
    fun `renders 360dp phone portrait browse full shell preview`() {
        capture("browse_phone_360dp_populated.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled phone browse grid preview`() {
        capture("browse_phone_scrolled.png", scrollTo = "Harbor Film 10")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        capture("browse_compact_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait browse full shell preview`() {
        capture("browse_tablet_portrait_normal.png", minDistinctColors = 20)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders tablet landscape browse full shell preview`() {
        capture("browse_tablet_landscape_normal.png", minDistinctColors = 20)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders list mode phone full shell preview`() {
        capture(
            "browse_phone_list_mode.png",
            minDistinctColors = 10,
            state = previewState(query = DiscoveryQueryUi(layout = DiscoveryLayout.List))
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders active filters and sort phone full shell preview`() {
        val query = DiscoveryQueryUi(
            filter = DiscoveryFilterUi(
                chips = listOf(
                    DiscoveryFilterChip("genre-drama", "Genre: Drama"),
                    DiscoveryFilterChip("year-2020s", "Year: 2020-2024")
                ),
                appliedCount = 2
            ),
            sort = DiscoverySortDraft.fromTokens(
                listOf("rating_desc"),
                DiscoverySortDraft.TITLE_ASC
            )
        )
        capture("browse_phone_active_filters.png", state = previewState(query = query))
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long titles phone preview`() {
        capture("browse_phone_long_titles.png", state = previewState(longTitles = true))
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork Port Light fallback preview`() {
        capture(
            "browse_phone_missing_art.png",
            minDistinctColors = 8,
            state = previewState(missingArt = true),
            artwork = false
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL phone preview at 200 percent text`() {
        capture(
            "browse_phone_rtl_arabic_text_200.png",
            minDistinctColors = 12,
            state = previewState(arabic = true, longTitles = true),
            rtl = true,
            fontScale = 2f
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone grid refresh failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.Grid,
            paging = false,
            film = 10,
            name = "browse_phone_grid_refresh_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone list refresh failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.List,
            paging = false,
            film = 10,
            name = "browse_phone_list_refresh_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone grid paging failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.Grid,
            paging = true,
            film = 12,
            name = "browse_phone_grid_paging_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone list paging failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.List,
            paging = true,
            film = 12,
            name = "browse_phone_list_paging_failure_fixed.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape paging failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.Grid,
            paging = true,
            film = 12,
            name = "browse_compact_landscape_paging_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL 200 percent refresh failure with visible retry preview`() {
        val image = capture(
            "browse_phone_rtl_refresh_failure_fixed.png",
            minDistinctColors = 12,
            state = previewState(arabic = true, longTitles = true).updateLoaded {
                copy(refreshError = context.getString(R.string.browse_refreshFailed))
            },
            rtl = true,
            fontScale = 2f,
            artwork = false
        )
        assertRecovery(image, "RTL refresh failure", Failure.Refresh)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders 360dp phone normal grid preview with current navigation`() {
        capture("browse_phone_360dp_640_normal_grid.png", checkNormal = true)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders 360dp phone normal list preview with current navigation`() {
        capture(
            "browse_phone_360dp_640_normal_list.png",
            minDistinctColors = 10,
            state = previewState(query = DiscoveryQueryUi(layout = DiscoveryLayout.List)),
            checkNormal = true
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders 360dp Arabic 200 percent normal grid preview`() {
        capture(
            "browse_phone_360dp_arabic_200_normal_grid.png",
            minDistinctColors = 12,
            state = previewState(arabic = true, longTitles = true),
            rtl = true,
            fontScale = 2f,
            artwork = false,
            checkNormal = true
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `renders 360dp phone 200 percent combined errors grid preview`() {
        captureCombined(
            DiscoveryLayout.Grid,
            arabic = false,
            compact = false,
            name = "browse_phone_360dp_200_combined_grid.png",
            minimumColors = 12
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `renders 360dp phone 200 percent combined errors list preview`() {
        captureCombined(
            DiscoveryLayout.List,
            arabic = false,
            compact = false,
            name = "browse_phone_360dp_200_combined_list.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders Arabic 360dp 200 percent combined errors grid preview`() {
        captureCombined(
            DiscoveryLayout.Grid,
            arabic = true,
            compact = false,
            name = "browse_phone_360dp_arabic_200_combined_grid.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders Arabic 360dp 200 percent combined errors list preview`() {
        captureCombined(
            DiscoveryLayout.List,
            arabic = true,
            compact = false,
            name = "browse_phone_360dp_arabic_200_combined_list.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape combined errors grid preview`() {
        captureCombined(
            DiscoveryLayout.Grid,
            arabic = false,
            compact = true,
            name = "browse_compact_landscape_combined_grid.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape combined errors list preview`() {
        captureCombined(
            DiscoveryLayout.List,
            arabic = false,
            compact = true,
            name = "browse_compact_landscape_combined_list.png",
            minimumColors = 12
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders 360dp deep list refresh failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.List,
            paging = false,
            film = 8,
            name = "browse_phone_360dp_deep_list_refresh_failure.png",
            minimumColors = 10
        )
    }

    private enum class Failure(val message: Int, val compact: Int) {
        Refresh(R.string.browse_refreshFailed, R.string.browse_refreshFailedCompact),
        Paging(R.string.browse_loadMoreFailed, R.string.browse_loadMoreFailedCompact)
    }

    private fun captureFailure(
        layout: DiscoveryLayout,
        paging: Boolean,
        film: Int,
        name: String,
        minimumColors: Int
    ) {
        val failure = if (paging) Failure.Paging else Failure.Refresh
        val message = context.getString(failure.message)
        val state = previewState(query = DiscoveryQueryUi(layout = layout)).updateLoaded {
            if (paging) copy(loadMoreError = message) else copy(refreshError = message)
        }
        val image = capture(name, minimumColors, state, scrollTo = "Harbor Film $film")
        assertRecovery(image, name, failure)
    }

    private fun captureCombined(
        layout: DiscoveryLayout,
        arabic: Boolean,
        compact: Boolean,
        name: String,
        minimumColors: Int
    ) {
        val genre = if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
        val query = DiscoveryQueryUi(
            filter = DiscoveryFilterUi(
                chips = listOf(DiscoveryFilterChip("genre-filter", genre)),
                appliedCount = 1
            ),
            sort = DiscoverySortDraft.fromTokens(listOf("year_desc"), DiscoverySortDraft.TITLE_ASC),
            layout = layout
        )
        val state = previewState(arabic = arabic, query = query).updateLoaded {
            copy(
                refreshError = context.getString(R.string.browse_refreshFailed),
                loadMoreError = context.getString(R.string.browse_loadMoreFailed)
            )
        }
        val image = capture(
            name,
            minimumColors,
            state,
            rtl = arabic,
            fontScale = if (compact) 1f else 2f,
            artwork = !arabic,
            scrollTo = when {
                compact -> null
                arabic -> "أضواء المرفأ"
                else -> "Harbor Lights"
            }
        )
        val retries = assertRecovery(image, name, Failure.Refresh, Failure.Paging)
        assertCombinedMedia(image, layout.viewportTag, name, retries)
        composeRule.onNodeWithText(genre).assertIsDisplayed()
        composeRule.onNodeWithTag("browse-filter").assertIsDisplayed()
        composeRule.onNodeWithTag("browse-sort").assertIsDisplayed()
    }

    private fun assertRecovery(image: Bitmap, label: String, vararg failures: Failure): List<Rect> {
        failures.forEach { failure ->
            val text = context.getString(failure.compact)
            val bounds = composeRule.onNodeWithText(text).visibleBounds()
            assertRendered(bounds, image, "$label $failure message")
            composeRule.onNodeWithContentDescription(context.getString(failure.message))
                .assertIsDisplayed()
        }
        val retries = composeRule.onAllNodesWithText(context.getString(R.string.common_tryAgain))
        retries.assertCountEquals(failures.size)
        val minimum = MarinerSpacing.minTouchTarget.value * density
        return failures.indices.map { index ->
            val bounds = retries[index]
                .assertIsDisplayed()
                .assertHasClickAction()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "$label retry $index too small: $bounds",
                bounds.width >= minimum - 0.5f && bounds.height >= minimum - 0.5f
            )
            assertRendered(bounds, image, "$label retry $index")
            bounds
        }.sortedBy { it.top }
    }

    private fun assertCombinedMedia(
        image: Bitmap,
        scrollableTag: String,
        label: String,
        retries: List<Rect>
    ) {
        val scrollable = composeRule.onNodeWithTag(scrollableTag).visibleBounds()
        val topRetry = retries.first()
        val bottomRetry = retries.last()
        assertTrue(
            "$label refresh retry should sit above $scrollable: $topRetry",
            topRetry.bottom <= scrollable.top + 1f
        )
        assertTrue(
            "$label load-more retry should sit below $scrollable: $bottomRetry",
            bottomRetry.top >= scrollable.bottom - 1f
        )
        assertTrue(
            "$label recovery should leave useful media space: $scrollable",
            scrollable.height >= MarinerSpacing.minTouchTarget.value * 2f * density - 1f
        )
        val cards = listOf(
            "browse-accessible-card",
            "browse-poster-card",
            "browse-list-row"
        ).flatMap { tag -> composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes() }
        val visibleMedia = cards.any { node ->
            val bounds = node.boundsInRoot
            minOf(bounds.bottom, scrollable.bottom) -
                maxOf(bounds.top, scrollable.top) >=
                MarinerSpacing.minTouchTarget.value * density * 0.75f
        }
        assertTrue(
            "$label expected rendered media inside $scrollable",
            visibleMedia
        )
        assertRegionPopulated(image, scrollable, "$label media")
    }

    private fun assertRendered(bounds: Rect, image: Bitmap, label: String) {
        assertTrue(
            "$label must be fully visible inside capture: $bounds",
            bounds.left >= -0.5f &&
                bounds.top >= -0.5f &&
                bounds.right <= image.width + 0.5f &&
                bounds.bottom <= image.height + 0.5f
        )
        assertRegionPopulated(image, bounds, label)
    }
}
