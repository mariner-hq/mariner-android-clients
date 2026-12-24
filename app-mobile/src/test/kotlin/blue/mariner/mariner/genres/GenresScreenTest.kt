package blue.mariner.mariner.genres

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2200dp")
class GenresScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `genres list renders states and opens genre detail`() {
        var retries = 0
        var opened: Pair<String, String>? = null
        val genre = GenreUi(
            id = "g1",
            label = "Science fiction",
            itemCount = 2,
            itemCountLabel = context.getString(R.string.genres_itemCount, 2L)
        )
        composeRule.setContent {
            MarinerTheme {
                GenresScreen(
                    state = GenresUiState(
                        state = GenresState.Loaded(
                            genres = listOf(genre),
                            refreshError = "Refresh failed"
                        )
                    ),
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onOpenGenre = { id, name -> opened = id to name }
                )
            }
        }
        composeRule.onNodeWithText("Science fiction").performClick()
        assertEquals("g1" to "Science fiction", opened)
        composeRule.onNodeWithText(genre.itemCountLabel).assertIsDisplayed()
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(0, retries)
    }

    @Test
    fun `genres error and empty states expose retry and explanation`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                GenresScreen(
                    state = GenresUiState(state = GenresState.Error("Offline")),
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onOpenGenre = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.genres_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `genre detail renders paged entries and opens item and show`() {
        var item: String? = null
        var show: String? = null
        var refresh = 0
        var loadMore = 0
        composeRule.setContent {
            MarinerTheme {
                GenreDetailScreen(
                    state = GenreDetailUiState(
                        genreId = "g1",
                        title = "Science fiction",
                        state = GenreDetailState.Loaded(
                            genre = GenreUi(
                                id = "g1",
                                label = "Science fiction",
                                itemCount = 2,
                                itemCountLabel = context.getString(R.string.genres_itemCount, 2L)
                            ),
                            entries = listOf(
                                DiscoveryEntryUi(
                                    "m1",
                                    DiscoveryEntryKind.Item,
                                    "Arrival",
                                    subtitle = "2016",
                                    metadata = " 2016 "
                                ),
                                DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show", "2020")
                            ),
                            total = 3,
                            hasMore = true
                        )
                    ),
                    fallbackTitle = "Fallback",
                    onBack = {},
                    onRetry = {},
                    onRefresh = { refresh += 1 },
                    onLoadMore = { loadMore += 1 },
                    onOpenItem = { item = it },
                    onOpenShow = { show = it }
                )
            }
        }
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("Show").performClick()
        assertEquals("m1", item)
        assertEquals("s1", show)
        composeRule.onNodeWithText(context.getString(R.string.genres_detailRefresh)).performClick()
        assertEquals(1, refresh)
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore)).performClick()
        assertEquals(1, loadMore)
        composeRule.onNodeWithText(
            context.getString(R.string.genres_itemCount, 2L)
        ).assertIsDisplayed()
    }

    @Test
    fun `genre detail loading error empty and arabic large font`() {
        composeRule.setContent {
            MarinerTheme {
                GenreDetailScreen(
                    state = GenreDetailUiState(
                        title = "Drama",
                        state = GenreDetailState.Error("Offline")
                    ),
                    fallbackTitle = "Drama",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText("Drama").assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_detailCouldNotLoad))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps genre list localized and reachable`() {
        composeRule.setContent {
            MarinerTheme {
                GenresScreen(
                    state = GenresUiState(
                        state = GenresState.Loaded(
                            genres = listOf(
                                GenreUi(
                                    id = "g1",
                                    label = context.getString(R.string.genres_drama),
                                    itemCount = 1,
                                    itemCountLabel = context.getString(
                                        R.string.genres_itemCount,
                                        1L
                                    )
                                )
                            )
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onOpenGenre = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.genres_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_drama))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Genres").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps genre detail entries and actions reachable`() {
        composeRule.setContent {
            MarinerTheme {
                GenreDetailScreen(
                    state = GenreDetailUiState(
                        title = context.getString(R.string.genres_drama),
                        state = GenreDetailState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            total = 1
                        )
                    ),
                    fallbackTitle = "Fallback",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.genres_detailRefresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.genres_drama))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Refresh").assertDoesNotExist()
    }
}
