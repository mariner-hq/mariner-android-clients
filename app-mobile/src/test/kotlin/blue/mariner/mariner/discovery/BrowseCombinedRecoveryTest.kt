package blue.mariner.mariner.discovery

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class BrowseCombinedRecoveryTest : BrowseGeometryFixture() {
    private fun recoveryQuery(layout: DiscoveryLayout, arabic: Boolean): DiscoveryQueryUi =
        DiscoveryQueryUi(
            filter = DiscoveryFilterUi(
                chips = listOf(
                    DiscoveryFilterChip(
                        "genre-filter",
                        if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
                    )
                ),
                appliedCount = 1
            ),
            sort = DiscoverySortDraft.fromTokens(
                listOf("year_desc"),
                DiscoverySortDraft.TITLE_ASC
            ),
            layout = layout
        )

    private fun combinedFailureState(
        layout: DiscoveryLayout,
        arabic: Boolean = false,
        entries: List<DiscoveryEntryUi> = populatedEntries(
            count = 24,
            arabic = arabic
        )
    ): BrowseUiState = browseState(
        entries = entries,
        query = recoveryQuery(layout, arabic),
        hasMore = true,
        nextOffset = 24,
        total = 37
    ).let { state ->
        val loaded = state.state as BrowseState.Loaded
        state.copy(
            state = loaded.copy(
                refreshError = context.getString(R.string.browse_refreshFailed),
                loadMoreError = context.getString(R.string.browse_loadMoreFailed)
            )
        )
    }

    private fun assertSingleRecoveryRetry(
        tag: String,
        scrollableTag: String,
        above: Boolean,
        bounds: SafeContentBounds
    ) {
        val retry = composeRule.onNodeWithTag(tag)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        assertTrue(
            "$tag target too narrow: $retry",
            retry.width >= minTarget - 0.5f
        )
        assertTrue(
            "$tag outside safe content: $retry bounds=$bounds",
            retry.top >= bounds.top - 1f &&
                retry.bottom <= bounds.bottom + 1f &&
                retry.left >= bounds.left - 1f &&
                retry.right <= bounds.right + 1f
        )
        val scrollable = composeRule.onNodeWithTag(scrollableTag)
            .fetchSemanticsNode().boundsInRoot
        if (above) {
            assertTrue(
                "$tag should sit above $scrollable: $retry",
                retry.bottom <= scrollable.top + 1f
            )
        } else {
            assertTrue(
                "$tag should sit below $scrollable: $retry",
                retry.top >= scrollable.bottom - 1f
            )
        }
    }

    private fun runRecoveryTransitions(arabic: Boolean, compactLandscape: Boolean) {
        val densityScale = density
        val fontScale = if (compactLandscape) 1f else 2f
        val refreshError = context.getString(R.string.browse_refreshFailed)
        val loadMoreError = context.getString(R.string.browse_loadMoreFailed)
        var refreshes = 0
        var loadMores = 0
        var state by mutableStateOf(
            browseState(
                entries = populatedEntries(count = 24, arabic = arabic),
                query = recoveryQuery(DiscoveryLayout.Grid, arabic),
                hasMore = true,
                nextOffset = 24,
                total = 37
            )
        )
        setBrowseInShell(
            state = { state },
            rtl = arabic,
            fontScale = fontScale,
            onRefresh = {
                refreshes += 1
                state = state.updateLoaded { copy(isRefreshing = true, refreshError = null) }
            },
            onLoadMore = {
                loadMores += 1
                state = state.updateLoaded { copy(isLoadingMore = true, loadMoreError = null) }
            }
        )
        val bounds = safeContentBounds(compactLandscape = compactLandscape)
        for (layout in listOf(DiscoveryLayout.Grid, DiscoveryLayout.List)) {
            val scrollableTag = if (layout == DiscoveryLayout.List) {
                "browse-list"
            } else {
                "browse-grid"
            }
            val initialRefreshErrors = refreshes
            val initialLoadMores = loadMores
            composeRule.runOnIdle {
                state = browseState(
                    entries = populatedEntries(count = 24, arabic = arabic),
                    query = recoveryQuery(layout, arabic),
                    hasMore = true,
                    nextOffset = 24,
                    total = 37
                )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-retry-refresh").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-retry-load-more").assertDoesNotExist()
            composeRule.onNodeWithTag(scrollableTag).assertIsDisplayed()
            composeRule.onNodeWithTag("browse-filter").assertIsDisplayed()
            composeRule.onNodeWithTag("browse-sort").assertIsDisplayed()
            composeRule.onNodeWithText(
                if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
            ).assertIsDisplayed()
            val activeRadio = if (layout == DiscoveryLayout.Grid) {
                R.string.browse_gridView
            } else {
                R.string.browse_listView
            }
            composeRule.onNodeWithContentDescription(context.getString(activeRadio))
                .assertIsSelected()

            // Refresh failure transitions in from normal with one operation only.
            composeRule.runOnIdle {
                state = state.updateLoaded { copy(refreshError = refreshError) }
            }
            composeRule.waitForIdle()
            assertSingleRecoveryRetry(
                tag = "browse-retry-refresh",
                scrollableTag = scrollableTag,
                above = true,
                bounds = bounds
            )
            composeRule.onNodeWithTag("browse-retry-load-more").assertDoesNotExist()
            composeRule.onNodeWithContentDescription(refreshError).assertIsDisplayed()

            // Paging failure joins the refresh failure without hiding either retry.
            composeRule.runOnIdle {
                state = state.updateLoaded { copy(loadMoreError = loadMoreError) }
            }
            composeRule.waitForIdle()
            assertCombinedRecoveryGeometry(
                scrollableTag = scrollableTag,
                arabic = arabic,
                compactLandscape = compactLandscape
            )

            // Bottom retry is operation-specific and keeps the refresh recovery.
            composeRule.onNodeWithTag("browse-retry-load-more").performClick()
            composeRule.waitForIdle()
            assertEquals(initialLoadMores + 1, loadMores)
            assertEquals(initialRefreshErrors, refreshes)
            composeRule.onNodeWithTag("browse-refresh-feedback").assertIsDisplayed()
            composeRule.onNodeWithContentDescription(refreshError).assertIsDisplayed()
            assertSingleRecoveryRetry(
                tag = "browse-retry-refresh",
                scrollableTag = scrollableTag,
                above = true,
                bounds = bounds
            )
            composeRule.onNodeWithTag("browse-retry-load-more").assertDoesNotExist()
            composeRule.runOnIdle {
                state = state.updateLoaded { copy(isLoadingMore = false, loadMoreError = null) }
            }
            composeRule.waitForIdle()

            // Top retry is operation-specific and clears the refresh recovery.
            composeRule.onNodeWithTag("browse-retry-refresh").performClick()
            composeRule.waitForIdle()
            assertEquals(initialRefreshErrors + 1, refreshes)
            assertEquals(initialLoadMores + 1, loadMores)
            composeRule.onNodeWithTag("browse-refresh-feedback").assertIsDisplayed()
            composeRule.onNodeWithContentDescription(
                context.getString(R.string.browse_loadingAccessibility)
            ).assertIsDisplayed()
            composeRule.runOnIdle {
                state = state.updateLoaded { copy(isRefreshing = false, refreshError = null) }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
            composeRule.onNodeWithContentDescription(refreshError).assertDoesNotExist()
            composeRule.onNodeWithContentDescription(loadMoreError).assertDoesNotExist()
            composeRule.onNodeWithTag(scrollableTag).assertIsDisplayed()
            composeRule.onNodeWithText(
                if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
            ).assertIsDisplayed()
            composeRule.onNodeWithContentDescription(context.getString(activeRadio))
                .assertIsSelected()
            val mediaTags = if (layout == DiscoveryLayout.List) {
                listOf("browse-list-row")
            } else if (fontScale >= 1.5f) {
                listOf("browse-accessible-card")
            } else {
                listOf("browse-poster-card")
            }
            val media = mediaTags.flatMap { tag ->
                composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
            }
            assertTrue(
                "normal state must restore media after recovery",
                media.any { node ->
                    val b = node.boundsInRoot
                    minOf(b.bottom, bounds.bottom) - maxOf(b.top, bounds.top) >=
                        MarinerSpacing.minTouchTarget.value * densityScale * 0.75f
                }
            )
        }
    }

    private fun assertCombinedRecoveryGeometry(
        scrollableTag: String,
        arabic: Boolean = false,
        compactLandscape: Boolean = false
    ) {
        val densityScale = density
        val bounds = safeContentBounds(compactLandscape = compactLandscape)
        val scrollable = composeRule.onNodeWithTag(scrollableTag)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val tryAgain = context.getString(R.string.common_tryAgain)
        val retryNodes = composeRule.onAllNodesWithText(tryAgain)
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
        assertTrue(
            "expected two distinct retry targets, got ${retryNodes.size}",
            retryNodes.size == 2
        )
        val minTarget = MarinerSpacing.minTouchTarget.value * densityScale
        retryNodes.forEachIndexed { index, node ->
            val b = node.boundsInRoot
            assertTrue(
                "retry $index too small: ${b.width}x${b.height}",
                b.width >= minTarget - 0.5f && b.height >= minTarget - 0.5f
            )
            assertTrue(
                "retry $index outside safe content: $b bounds=$bounds",
                b.top >= bounds.top - 1f &&
                    b.bottom <= bounds.bottom + 1f &&
                    b.left >= bounds.left - 1f &&
                    b.right <= bounds.right + 1f
            )
        }
        val topRetry = retryNodes.first().boundsInRoot
        val bottomRetry = retryNodes.last().boundsInRoot
        assertTrue(
            "refresh retry should sit above scrollable content: $topRetry vs $scrollable",
            topRetry.bottom <= scrollable.top + 1f
        )
        assertTrue(
            "load-more retry should sit below scrollable content: $bottomRetry vs $scrollable",
            bottomRetry.top >= scrollable.bottom - 1f
        )
        assertTrue(
            "both retry targets must be ordered inside content: $topRetry $bottomRetry",
            topRetry.bottom <= bottomRetry.top + 1f
        )
        assertTrue(
            "recovery must leave useful media space: scrollable=$scrollable " +
                "safe=$bounds",
            scrollable.height >= MarinerSpacing.minTouchTarget.value * 2f * densityScale - 1f
        )
        val cards = composeRule.onAllNodesWithTag(
            if (scrollableTag == "browse-grid") "browse-accessible-card" else "browse-list-row"
        ).fetchSemanticsNodes().ifEmpty {
            composeRule.onAllNodesWithTag("browse-poster-card").fetchSemanticsNodes()
        }
        val visibleMedia = cards.any { node ->
            val b = node.boundsInRoot
            minOf(b.bottom, scrollable.bottom) - maxOf(b.top, scrollable.top) >=
                MarinerSpacing.minTouchTarget.value * densityScale * 0.75f
        }
        val cardBounds = cards.map { it.boundsInRoot }
        assertTrue(
            "expected visible media content inside $scrollable; cards=$cardBounds",
            visibleMedia
        )
        composeRule.onNodeWithTag("browse-filter").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent combined failures keep both retries and media visible`() {
        assertBothLayouts(arabic = false, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `arabic 200 percent combined failures keep both retries and media visible`() {
        assertBothLayouts(arabic = true, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape combined failures keep both retries and media visible`() {
        assertBothLayouts(arabic = false, compactLandscape = true)
    }

    private fun assertBothLayouts(arabic: Boolean, compactLandscape: Boolean) {
        var state by mutableStateOf(combinedFailureState(DiscoveryLayout.Grid, arabic))
        setBrowseInShell(
            state = { state },
            rtl = arabic,
            fontScale = if (compactLandscape) 1f else 2f
        )
        for (layout in listOf(DiscoveryLayout.Grid, DiscoveryLayout.List)) {
            composeRule.runOnIdle { state = combinedFailureState(layout, arabic) }
            composeRule.waitForIdle()
            assertCombinedRecoveryGeometry(layout.viewportTag, arabic, compactLandscape)
        }
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent English combined recovery transitions stay reachable`() {
        runRecoveryTransitions(arabic = false, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent Arabic combined recovery transitions stay reachable`() {
        runRecoveryTransitions(arabic = true, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape combined recovery transitions stay reachable`() {
        runRecoveryTransitions(arabic = false, compactLandscape = true)
    }
}
