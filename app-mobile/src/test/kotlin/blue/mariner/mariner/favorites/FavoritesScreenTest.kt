package blue.mariner.mariner.favorites

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.BrowseState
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
@Config(qualifiers = "w600dp-h2000dp")
class FavoritesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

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
