package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class BrowseScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone labels open filters and sort and closing sort leaves query unchanged`() {
        var filters = 0
        var sorts = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Cinema",
                        state = BrowseState.Loaded(
                            entries = populatedEntries(3),
                            total = 3,
                            nextOffset = 3,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onOpenFilters = { filters++ },
                    onApplySort = { sorts++ }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_filters))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, filters)
        composeRule.onNodeWithText(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_sortAddTiebreaker))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.common_close)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply)).assertDoesNotExist()
        assertEquals(0, sorts)
    }

    @Test
    fun `loading state exposes accessible progress and library title`() {
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(libraryTitle = "Movies"),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText("Movies").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_loadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `loaded state renders library metadata entries and detail navigation`() {
        var backs = 0
        var openedItems = mutableListOf<String>()
        var openedShows = mutableListOf<String>()
        val typeLabel = context.getString(R.string.home_libraryTypeMovie)
        val content = BrowseState.Loaded(
            entries = listOf(
                DiscoveryEntryUi(
                    id = "movie-1",
                    kind = DiscoveryEntryKind.Item,
                    title = "Arrival",
                    subtitle = "2016"
                ),
                DiscoveryEntryUi(
                    id = "show-1",
                    kind = DiscoveryEntryKind.Show,
                    title = "The Show",
                    subtitle = "2020",
                    metadata = "8 episodes",
                    hasArtwork = true
                )
            ),
            total = 2,
            nextOffset = 2,
            hasMore = false
        )
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Cinema",
                        typeLabel = typeLabel,
                        state = content
                    ),
                    onBack = { backs += 1 },
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = { openedItems += it },
                    onOpenShow = { openedShows += it }
                )
            }
        }

        composeRule.onNodeWithText("Cinema").assertIsDisplayed()
        composeRule.onNodeWithText(typeLabel).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 2))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_endOfLibrary))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("The Show").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        assertEquals(listOf("show-1"), openedShows)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_refreshDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `short grid fills twice then keeps a manual fallback across restoration`() {
        var loadMores = 0
        val restoration = StateRestorationTester(composeRule)
        var state by mutableStateOf(
            BrowseUiState(
                libraryTitle = "Movies",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                state = BrowseState.Loaded(
                    entries = listOf(
                        DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "First")
                    ),
                    total = 3,
                    nextOffset = 1,
                    hasMore = true
                )
            )
        )
        restoration.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = { loadMores += 1 },
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(1, loadMores)
        // A server returning duplicate rows can advance the offset indefinitely.
        for (next in 2L..4L) {
            state = state.copy(
                state = (state.state as BrowseState.Loaded).copy(nextOffset = next, total = 100L)
            )
            composeRule.waitForIdle()
            assertEquals(2, loadMores)
        }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        assertEquals(2, loadMores)
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(3, loadMores)

        state = state.copy(
            state = (state.state as BrowseState.Loaded).copy(isLoadingMore = true)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.common_loadingMore))
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun `tv library header uses show count while movie and music use items`() {
        var state by mutableStateOf(
            BrowseUiState(
                libraryTitle = "Series",
                typeLabel = context.getString(R.string.home_libraryTypeTv),
                libraryType = "tv",
                state = BrowseState.Loaded(
                    entries = listOf(
                        DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "The Show")
                    ),
                    total = 4,
                    nextOffset = 1,
                    hasMore = false
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.browse_showCount, 4))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 4))
            .assertDoesNotExist()

        state = state.copy(
            libraryType = "movie",
            typeLabel = context.getString(R.string.home_libraryTypeMovie)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 4))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_showCount, 4))
            .assertDoesNotExist()

        state = state.copy(
            libraryType = "music",
            typeLabel = context.getString(R.string.home_libraryTypeMusic)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 4))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_showCount, 4))
            .assertDoesNotExist()
    }

    @Test
    fun `grid scroll position restores across saved instance state`() {
        val entries = (1..40).map { index ->
            DiscoveryEntryUi(
                id = "movie-$index",
                kind = DiscoveryEntryKind.Item,
                title = "Library Item $index",
                subtitle = "2020"
            )
        }
        val state = BrowseUiState(
            libraryTitle = "Movies",
            typeLabel = context.getString(R.string.home_libraryTypeMovie),
            libraryType = "movie",
            state = BrowseState.Loaded(
                entries = entries,
                total = entries.size.toLong(),
                nextOffset = entries.size.toLong(),
                hasMore = false
            )
        )
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText("Library Item 30"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Library Item 30").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Library Item 30").assertIsDisplayed()
        composeRule.onNodeWithText("Library Item 1").assertDoesNotExist()
    }

    @Test
    fun `duplicate entries render without lazy key collisions`() {
        val duplicate = DiscoveryEntryUi("movie-1", DiscoveryEntryKind.Item, "Arrival")
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = listOf(duplicate, duplicate.copy(title = "Arrival Again")),
                            total = 2,
                            nextOffset = 2,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("Arrival Again").assertIsDisplayed()
    }

    @Test
    fun `artwork descriptions only mention missing art and avoid duplicate titles`() {
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "With Art",
                                    hasArtwork = true
                                ),
                                DiscoveryEntryUi(
                                    id = "m2",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "No Art",
                                    hasArtwork = false
                                )
                            ),
                            total = 2,
                            nextOffset = 2,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText("With Art").assertIsDisplayed()
        composeRule.onNodeWithText("No Art").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("With Art").assertCountEquals(0)
    }

    @Test
    fun `empty state explains the library is empty and supports refresh`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Empty",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        state = BrowseState.Loaded(
                            entries = emptyList(),
                            total = 0,
                            nextOffset = 0,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.browse_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_emptyMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_refreshDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `error state renders localized message and retry`() {
        var retries = 0
        val message = context.getString(R.string.errors_offline)
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        state = BrowseState.Error(message)
                    ),
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.browse_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `refresh and load more errors keep entries and expose separate retries`() {
        var refreshes = 0
        var loadMores = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "First")
                            ),
                            total = 3,
                            nextOffset = 1,
                            hasMore = true,
                            refreshError = context.getString(R.string.browse_refreshFailed),
                            loadMoreError = context.getString(R.string.browse_loadMoreFailed)
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onLoadMore = { loadMores += 1 },
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.browse_refreshFailedCompact))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_loadMoreFailedCompact))
            .assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.browse_refreshFailed)
        ).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.browse_loadMoreFailed)
        ).assertCountEquals(1)
        composeRule.onNodeWithText("First").assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.common_tryAgain))
            .assertCountEquals(2)
        composeRule.onNodeWithTag("browse-retry-refresh").performClick()
        composeRule.onNodeWithTag("browse-retry-load-more").performClick()
        assertEquals(1, refreshes)
        assertEquals(1, loadMores)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized browse strings and touch targets`() {
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            total = 3,
                            nextOffset = 1,
                            hasMore = true
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.home_libraryTypeMovie))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_refreshDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Load more").assertDoesNotExist()
    }
}
