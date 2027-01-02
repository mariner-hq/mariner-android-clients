package blue.mariner.mariner.discovery

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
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
internal class BrowseRecoveryTest : BrowseGeometryFixture() {
    private fun assertInlineErrorVisible(
        fullMessage: String,
        visibleMessage: String,
        bounds: SafeContentBounds
    ) {
        composeRule.onNode(
            hasContentDescription(fullMessage) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(visibleMessage).assertIsDisplayed()
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val retryBounds = retry.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "retry outside safe content: $retryBounds bounds=$bounds",
            retryBounds.top >= bounds.top - 1f &&
                retryBounds.bottom <= bounds.bottom + 1f &&
                retryBounds.left >= bounds.left - 1f &&
                retryBounds.right <= bounds.right + 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone grid dynamic refresh failure shows retry above anchored filtered content`() {
        assertRefreshRecovery(arabic = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL 200 percent dynamic refresh failure keeps retry and anchor visible`() {
        assertRefreshRecovery(arabic = true)
    }

    private fun assertRefreshRecovery(arabic: Boolean) {
        var refreshes = 0
        var loadMores = 0
        val failure = context.getString(R.string.browse_refreshFailed)
        val compactFailure = context.getString(R.string.browse_refreshFailedCompact)
        val query = if (arabic) {
            DiscoveryQueryUi()
        } else {
            DiscoveryQueryUi(
                filter = DiscoveryFilterUi(
                    chips = listOf(DiscoveryFilterChip("genre-1", "Genre: Drama")),
                    appliedCount = 1
                ),
                sort = DiscoverySortDraft.fromTokens(
                    listOf("year_desc"),
                    DiscoverySortDraft.TITLE_ASC
                ),
                layout = DiscoveryLayout.Grid
            )
        }
        val entries = populatedEntries(count = if (arabic) 12 else 36, arabic = arabic)
        val anchor = if (arabic) entries[4].title else "Harbor Film 16"
        var state by mutableStateOf(browseState(entries = entries, query = query))
        setBrowseInShell(
            state = { state },
            rtl = arabic,
            fontScale = if (arabic) 2f else 1f,
            onRefresh = {
                refreshes += 1
                state = state.updateLoaded { copy(isRefreshing = true, refreshError = null) }
            },
            onLoadMore = { loadMores += 1 }
        )
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        val grid = composeRule.onNodeWithTag("browse-grid")
        if (arabic) grid.performScrollToIndex(4) else grid.performScrollToNode(hasText(anchor))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        if (!arabic) composeRule.onNodeWithText("Genre: Drama").assertIsDisplayed()
        val gridBefore = grid.fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText(anchor).assertIsDisplayed()
        val anchorBefore = composeRule.onNodeWithText(anchor, useUnmergedTree = arabic)
            .fetchSemanticsNode().boundsInRoot.top - gridBefore.top
        composeRule.onNodeWithText(entries.first().title).assertDoesNotExist()
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(isRefreshing = false, refreshError = failure) }
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val gridAfter = grid.fetchSemanticsNode().boundsInRoot
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "refresh retry should sit above grid: $retryBounds vs grid=$gridAfter",
            retryBounds.bottom <= gridAfter.top + 1f
        )
        val anchorAfter = composeRule.onNodeWithText(anchor, useUnmergedTree = arabic)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top - gridAfter.top
        assertEquals(anchorBefore, anchorAfter, 1f)
        if (!arabic) composeRule.onNodeWithText("Genre: Drama").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        assertEquals(0, loadMores)
        composeRule.onNodeWithTag("browse-refresh-feedback").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(anchor, useUnmergedTree = arabic).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(failure).assertDoesNotExist()
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(isRefreshing = false, refreshError = null) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithText(anchor, useUnmergedTree = arabic).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone list dynamic paging failure shows fully visible retry without scrolling`() {
        assertPagingRecovery(DiscoveryLayout.List, "Harbor Film 22")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone grid dynamic paging failure shows fully visible retry without scrolling`() {
        assertPagingRecovery(DiscoveryLayout.Grid, "Harbor Film 19")
    }

    private fun assertPagingRecovery(layout: DiscoveryLayout, anchor: String) {
        var refreshes = 0
        var loadMores = 0
        val failure = context.getString(R.string.browse_loadMoreFailed)
        val compactFailure = context.getString(R.string.browse_loadMoreFailedCompact)
        val entries = populatedEntries(count = 24)
        var state by mutableStateOf(
            browseState(
                entries = entries,
                query = DiscoveryQueryUi(layout = layout),
                hasMore = true,
                nextOffset = 24,
                total = 63
            )
        )
        setBrowseInShell(
            state = { state },
            onRefresh = { refreshes += 1 },
            onLoadMore = {
                loadMores += 1
                state = state.updateLoaded { copy(isLoadingMore = true, loadMoreError = null) }
            }
        )
        val viewport = composeRule.onNodeWithTag(layout.viewportTag)
        composeRule.waitForIdle()
        assertEquals(0, loadMores)
        viewport.performScrollToIndex(entries.size)
        composeRule.waitForIdle()
        assertEquals(1, loadMores)
        composeRule.onNodeWithText(anchor).assertIsDisplayed()
        val anchorBefore = composeRule.onNodeWithText(anchor)
            .fetchSemanticsNode().boundsInRoot.top - viewport.fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithTag("browse-load-more").assertIsNotEnabled()
        composeRule.waitForIdle()
        assertEquals(1, loadMores)
        assertEquals(0, refreshes)
        composeRule.onNodeWithText(context.getString(R.string.common_loadingMore))
            .assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(isLoadingMore = false, loadMoreError = failure) }
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        val after = viewport.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "paging retry should not overlap $layout: $retryBounds vs list=$after",
            retryBounds.top >= after.bottom - 1f
        )
        composeRule.onNodeWithTag("browse-load-more").assertDoesNotExist()
        assertEquals(1, loadMores)
        val anchorAfter = composeRule.onNodeWithText(anchor)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top - after.top
        assertEquals(anchorBefore, anchorAfter, 1f)
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(2, loadMores)
        assertEquals(0, refreshes)
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more").assertIsDisplayed()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            val more = populatedEntries(count = 36).drop(24)
            state = state.copy(
                state = loaded.copy(
                    entries = loaded.entries + more,
                    isLoadingMore = false,
                    hasMore = false,
                    nextOffset = 36,
                    offset = 24,
                    total = 63
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape dynamic failures keep retry inside safe content`() {
        var refreshes = 0
        var loadMores = 0
        val refreshFailure = context.getString(R.string.browse_refreshFailed)
        val compactRefreshFailure =
            context.getString(R.string.browse_refreshFailedCompact)
        val pagingFailure = context.getString(R.string.browse_loadMoreFailed)
        val compactPagingFailure = context.getString(R.string.browse_loadMoreFailedCompact)
        val entries = populatedEntries(count = 12)
        var state by mutableStateOf(
            browseState(entries = entries, hasMore = true, nextOffset = 12, total = 24)
        )
        setBrowseInShell(
            state = { state },
            onRefresh = {
                refreshes += 1
                state = state.updateLoaded { copy(isRefreshing = true, refreshError = null) }
            },
            onLoadMore = {
                loadMores += 1
                state = state.updateLoaded { copy(isLoadingMore = true, loadMoreError = null) }
            }
        )
        val bounds = safeContentBounds(compactLandscape = true)
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(isRefreshing = false, refreshError = refreshFailure) }
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(refreshFailure, compactRefreshFailure, bounds)
        val grid = composeRule.onNodeWithTag("browse-grid")
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact refresh retry should sit above grid: $retryBounds",
            retryBounds.bottom <= grid.fetchSemanticsNode().boundsInRoot.top + 1f
        )
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        assertEquals(0, loadMores)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(isRefreshing = false, refreshError = null) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(loadMoreError = pagingFailure) }
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(pagingFailure, compactPagingFailure, bounds)
        val pagingRetryBounds = composeRule.onNodeWithText(
            context.getString(R.string.common_tryAgain)
        ).fetchSemanticsNode().boundsInRoot
        val gridAfter = grid.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact paging retry should not overlap grid: $pagingRetryBounds",
            pagingRetryBounds.top >= gridAfter.bottom - 1f && gridAfter.height > 0f
        )
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        assertEquals(1, loadMores)
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL 200 percent dynamic paging failure keeps retry inside safe content`() {
        var loadMores = 0
        var refreshes = 0
        val failure = context.getString(R.string.browse_loadMoreFailed)
        val compactFailure = context.getString(R.string.browse_loadMoreFailedCompact)
        val entries = populatedEntries(count = 6, arabic = true)
        var state by mutableStateOf(
            browseState(entries = entries, hasMore = true, nextOffset = 6, total = 24)
        )
        setBrowseInShell(
            state = { state },
            rtl = true,
            fontScale = 2f,
            onRefresh = { refreshes += 1 },
            onLoadMore = {
                loadMores += 1
                state = state.updateLoaded { copy(isLoadingMore = true, loadMoreError = null) }
            }
        )
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasTestTag("browse-load-more"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-load-more").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            state = state.updateLoaded { copy(isLoadingMore = false, loadMoreError = failure) }
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        val gridAfter = composeRule.onNodeWithTag("browse-grid")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "RTL paging retry should not overlap grid: $retryBounds vs grid=$gridAfter",
            retryBounds.top >= gridAfter.bottom - 1f && gridAfter.height > 0f
        )
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(2, loadMores)
        assertEquals(0, refreshes)
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
    }
}
