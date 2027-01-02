package blue.mariner.mariner.favorites

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.visual.awaitContentDraw
import blue.mariner.mariner.visual.captureContent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2000dp")
class FavoritesScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun renderGrid(
        entries: List<DiscoveryEntryUi>,
        onOpen: (String) -> Unit,
        onRemove: (String) -> Unit,
        onLoadMore: (() -> Unit)? = null
    ) {
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = FavoritesUiState(
                        state = BrowseState.Loaded(
                            entries = entries,
                            total = if (onLoadMore == null) entries.size.toLong() else 31L,
                            hasMore = onLoadMore != null
                        ),
                        query = DiscoveryQueryUi(layout = DiscoveryLayout.Grid)
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = { onLoadMore?.invoke() },
                    onOpenItem = onOpen,
                    onRemove = onRemove
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Test
    @Config(qualifiers = "en-w840dp-h640dp")
    fun `tablet grid keeps named poster actions separate from removal`() {
        val entries = (1..10).map {
            DiscoveryEntryUi("$it", DiscoveryEntryKind.Item, "Harbor Film $it")
        }
        var opened = ""
        var removed = ""
        renderGrid(entries, onOpen = { opened = it }, onRemove = { removed = it })
        composeRule.awaitContentDraw()
        composeRule.captureContent(File("build/outputs/favorites/grid.png"), 16)
        val first = composeRule.onNodeWithText(entries.first().title).fetchSemanticsNode()
        val fifth = composeRule.onNodeWithText(entries[4].title)
        val node = fifth.fetchSemanticsNode()
        assertEquals(first.boundsInRoot.top, node.boundsInRoot.top, 1f)
        assertEquals(
            context.getString(R.string.favorites_openDescription, entries[4].title),
            node.config[SemanticsActions.OnClick].label
        )
        fifth.performClick()
        assertEquals("5", opened)
        assertEquals("", removed)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.favorites_removeDescription, entries[4].title)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("5", removed)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w360dp-h720dp", fontScale = 2f)
    fun `large RTL grid uses readable rows with named open remove and paging actions`() {
        val entries = (1..12).map {
            DiscoveryEntryUi("$it", DiscoveryEntryKind.Item, "أضواء المرفأ $it")
        }
        var removed = ""
        var opened = ""
        var pages = 0
        renderGrid(
            entries,
            onOpen = { opened = it },
            onRemove = { removed = it },
            onLoadMore = { pages++ }
        )
        composeRule.awaitContentDraw()
        composeRule.captureContent(File("build/outputs/favorites/rtl.png"), 16)
        val list = composeRule.onNode(hasScrollToIndexAction())
        val title = entries.first().title
        list.performScrollToNode(hasText(title))
        val first = composeRule.onNodeWithText(title)
        val node = first.fetchSemanticsNode()
        assertEquals(LayoutDirection.Rtl, node.layoutInfo.layoutDirection)
        assertEquals(
            context.getString(R.string.favorites_openDescription, title),
            node.config[SemanticsActions.OnClick].label
        )
        assertTrue(node.boundsInRoot.width > list.fetchSemanticsNode().boundsInRoot.width * 0.8f)
        first.performClick()
        assertEquals("1", opened)
        val remove = context.getString(R.string.favorites_removeDescription, entries.last().title)
        list.performScrollToNode(hasContentDescription(remove))
        composeRule.onNodeWithContentDescription(remove)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("12", removed)
        val more = context.getString(R.string.common_loadMore)
        list.performScrollToNode(hasText(more))
        composeRule.onNodeWithText(more).assertIsDisplayed()
        assertEquals(1, pages)
        composeRule.onNodeWithText(more).performClick()
        assertEquals(2, pages)
    }

    @Test
    fun `loading and error states expose localized copy and retry`() {
        val message = context.getString(R.string.errors_offline)
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(state = BrowseState.Error(message)),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.favorites_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).assertIsDisplayed()
    }

    @Test
    fun `loading state exposes progress and localized copy`() {
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(state = BrowseState.Loading),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.favorites_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.favorites_loadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `empty state explains how to add favorites`() {
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = BrowseState.Loaded(entries = emptyList(), total = 0)
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.favorites_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.favorites_emptyMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.favorites_refresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `populated state opens items removes with busy and errors and pages`() {
        var opened: String? = null
        var removed: String? = null
        var loadMores = 0
        val entry = DiscoveryEntryUi(
            id = "movie-1",
            kind = DiscoveryEntryKind.Item,
            title = "Arrival",
            subtitle = "2016",
            hasArtwork = false
        )
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = BrowseState.Loaded(
                            entries = listOf(
                                entry,
                                entry.copy(id = "movie-2", title = "Dune")
                            ),
                            total = 3,
                            hasMore = true,
                            loadMoreError = "Could not load more"
                        ),
                        busyItemIds = setOf("movie-2"),
                        itemErrors = mapOf(
                            "movie-1" to context.getString(R.string.favorites_removeFailed)
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = { loadMores += 1 },
                    onOpenItem = { opened = it },
                    onRemove = { removed = it }
                )
            }
        }

        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(2)
        composeRule.onNodeWithText("Arrival").assertIsDisplayed().performClick()
        assertEquals("movie-1", opened)
        composeRule.onNodeWithText(context.getString(R.string.favorites_removeFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.favorites_removeDescription, "Arrival")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("movie-1", removed)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.favorites_removeDescription, "Dune")
        ).assertIsNotEnabled()
        composeRule.onNodeWithText("Could not load more").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, loadMores)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2000dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps favorite rows and actions reachable`() {
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival",
                                    subtitle = "2016"
                                )
                            ),
                            total = 1
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.favorites_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.favorites_remove))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Favorites").assertDoesNotExist()
    }
}
