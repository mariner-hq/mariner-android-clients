package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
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
@Config(qualifiers = "w600dp-h2000dp")
class SearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun titleMatcher(): SemanticsMatcher =
        hasText(context.getString(R.string.search_title)) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun submitMatcher(): SemanticsMatcher =
        hasText(context.getString(R.string.search_submit)) and hasClickAction()

    @Test
    fun `idle search renders initial content and keyboard search submits query`() {
        var state by mutableStateOf(SearchUiState())
        var submits = 0
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = state,
                    onQueryChange = { state = state.copy(query = it) },
                    onSubmit = { submits += 1 },
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNode(titleMatcher()).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_initialTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_initialMessage))
            .assertIsDisplayed()
        val field = composeRule.onNode(hasSetTextAction())
        field.assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        field.performTextInput("arrival")
        composeRule.waitForIdle()
        assertEquals("arrival", state.query)
        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, submits)
        composeRule.onNode(submitMatcher())
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(2, submits)
    }

    @Test
    fun `loading state exposes accessible progress and disables submit`() {
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "arrival",
                        result = SearchResultState.Loading("arrival")
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.search_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.search_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNode(submitMatcher())
            .assertIsNotEnabled()
    }

    @Test
    fun `results render actionable suggestion count items and read-only people`() {
        var openedItems = mutableListOf<String>()
        var openedShows = mutableListOf<String>()
        var suggestions = mutableListOf<String>()
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = " arrival ",
                        result = SearchResultState.Success(
                            query = "arrival",
                            items = listOf(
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
                                    metadata = "8 episodes"
                                )
                            ),
                            people = listOf(
                                PersonUi(
                                    id = "person-1",
                                    name = "Jane Doe",
                                    subtitle = context.getString(
                                        R.string.search_creditCount,
                                        4L
                                    )
                                )
                            ),
                            suggestion = "arrivals",
                            total = 3
                        )
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = { suggestions += it },
                    onBack = {},
                    onOpenItem = { openedItems += it },
                    onOpenShow = { openedShows += it }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.search_suggestion, "arrivals"))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(hasClickAction())
            .performClick()
        assertEquals(listOf("arrivals"), suggestions)
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 3))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_items)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_people)).assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed()
        composeRule.onNodeWithText("2020, 8 episodes").assertIsDisplayed()
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_creditCount, 4L))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Jane Doe").assert(hasClickAction().not())
        composeRule.onNodeWithText("Arrival").assert(hasClickAction())
        composeRule.onNodeWithText("The Show").assert(hasClickAction())

        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("The Show").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        assertEquals(listOf("show-1"), openedShows)
    }

    @Test
    fun `results paging footer supports load more loading error retry and end state`() {
        var state by mutableStateOf(
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Success(
                    query = "arrival",
                    items = listOf(
                        DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                    ),
                    total = 45,
                    nextOffset = 20,
                    hasMore = true
                )
            )
        )
        var loadMores = 0
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = state,
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = { loadMores += 1 },
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, loadMores)

        state = state.copy(
            result = (state.result as SearchResultState.Success).copy(isLoadingMore = true)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.common_loadingMore))
            .assertIsDisplayed()
            .assertIsNotEnabled()

        state = state.copy(
            result = (state.result as SearchResultState.Success).copy(
                isLoadingMore = false,
                loadMoreError = context.getString(R.string.search_loadMoreFailed)
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.search_loadMoreFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(2, loadMores)

        state = state.copy(
            result = (state.result as SearchResultState.Success).copy(
                loadMoreError = null,
                hasMore = false
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.search_endOfResults))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertDoesNotExist()
    }

    @Test
    fun `empty results use the submitted result query and have no fake actions`() {
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "different unsubmitted text",
                        result = SearchResultState.Success(
                            query = "zzz",
                            items = emptyList(),
                            people = emptyList(),
                            suggestion = null
                        )
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.search_noResultsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.search_noResultsMessage, "zzz")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.search_noResultsMessage, "different unsubmitted text")
        ).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.search_noResultsTitle))
            .assert(hasClickAction().not())
    }

    @Test
    fun `duplicate result states render without lazy key collisions`() {
        val duplicate = DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
        val person = PersonUi("p1", "Jane Doe")
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "dup",
                        result = SearchResultState.Success(
                            query = "dup",
                            items = listOf(duplicate, duplicate),
                            people = listOf(person, person),
                            total = 4
                        )
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onAllNodesWithText("Arrival").assertCountEquals(2)
        composeRule.onAllNodesWithText("Jane Doe").assertCountEquals(2)
    }

    @Test
    fun `error state renders localized message retry and back`() {
        var retries = 0
        var backs = 0
        val message = context.getString(R.string.errors_offline)
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "arrival",
                        result = SearchResultState.Error(
                            query = "arrival",
                            message = message
                        )
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = { retries += 1 },
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = { backs += 1 },
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.search_errorTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2000dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized search strings`() {
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "arrival",
                        result = SearchResultState.Success(
                            query = "arrival",
                            items = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            people = listOf(PersonUi("p1", "Jane Doe", personSubtitle())),
                            suggestion = "arrivals",
                            total = 1,
                            hasMore = true
                        )
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }

        composeRule.onNode(titleMatcher()).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_items)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_people)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 1))
            .assertIsDisplayed()
        composeRule.onNode(submitMatcher())
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNode(hasSetTextAction())
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Items").assertDoesNotExist()
        composeRule.onNodeWithText("People").assertDoesNotExist()
    }

    private fun personSubtitle(): String = context.getString(R.string.search_creditCount, 4L)
}
