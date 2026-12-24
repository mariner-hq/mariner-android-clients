package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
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

    private fun pagedState(prefix: String, resultId: Long): SearchUiState = SearchUiState(
        query = prefix.lowercase(),
        result = SearchResultState.Success(
            query = prefix.lowercase(),
            items = (1..40).map { index ->
                DiscoveryEntryUi(
                    id = "$prefix-$index",
                    kind = DiscoveryEntryKind.Item,
                    title = "$prefix result $index",
                    subtitle = "2016"
                )
            },
            total = 40,
            resultId = resultId
        )
    )

    private fun titleMatcher(): SemanticsMatcher =
        hasText(context.getString(R.string.search_title)) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun submitMatcher(): SemanticsMatcher =
        hasText(context.getString(R.string.search_submit)) and hasClickAction()

    private fun setSearch(
        state: SearchUiState,
        onQueryChange: (String) -> Unit = {},
        onSubmit: () -> Unit = {},
        onRetry: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onSuggestionClick: (String) -> Unit = {},
        onBack: (() -> Unit)? = {},
        onOpenItem: (String) -> Unit = {},
        onOpenShow: (String) -> Unit = {},
        onOpenPerson: ((String, String) -> Unit)? = null,
        onScopeChange: (SearchScope) -> Unit = {},
        onClearQuery: () -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = state,
                    onQueryChange = onQueryChange,
                    onSubmit = onSubmit,
                    onRetry = onRetry,
                    onLoadMore = onLoadMore,
                    onSuggestionClick = onSuggestionClick,
                    onBack = onBack,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow,
                    onOpenPerson = onOpenPerson,
                    onScopeChange = onScopeChange,
                    onClearQuery = onClearQuery
                )
            }
        }
    }

    @Test
    fun `idle search renders discovery field scopes and explicit submit paths`() {
        var state by mutableStateOf(SearchUiState())
        var submits = 0
        var clears = 0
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
                    onOpenShow = {},
                    onClearQuery = {
                        clears += 1
                        state = state.copy(query = "", result = SearchResultState.Idle)
                    }
                )
            }
        }

        composeRule.onNode(titleMatcher()).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_initialTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_initialMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-all")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertIsSelected()
        SearchScope.entries.forEach { scope ->
            composeRule.onNodeWithTag("search-scope-${scope.name.lowercase()}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        val field = composeRule.onNode(hasSetTextAction())
        field.assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("search-clear-query").assertDoesNotExist()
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

        composeRule.onNodeWithTag("search-clear-query")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, clears)
        assertEquals("", state.query)
        field.assertIsFocused()
    }

    @Test
    fun `loading state exposes accessible progress and disables duplicate submit`() {
        setSearch(
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Loading("arrival")
            )
        )

        composeRule.onNodeWithText(context.getString(R.string.search_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.search_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNode(submitMatcher())
            .assertIsNotEnabled()
    }

    @Test
    fun `scope chips select scopes and keep selected semantics`() {
        var selected = mutableListOf<SearchScope>()
        setSearch(
            state = SearchUiState(query = "arrival"),
            onScopeChange = { selected += it }
        )
        composeRule.onNodeWithTag("search-scope-movies").performClick()
        composeRule.onNodeWithTag("search-scope-tv").performClick()
        composeRule.onNodeWithTag("search-scope-people").performClick()
        composeRule.waitForIdle()
        assertEquals(
            listOf(SearchScope.Movies, SearchScope.Tv, SearchScope.People),
            selected
        )
    }

    @Test
    @Config(qualifiers = "w600dp-h2000dp", fontScale = 2f)
    fun `large text uses an accessible scope menu instead of clipped chips`() {
        var selected = mutableListOf<SearchScope>()
        setSearch(
            state = SearchUiState(query = "arrival", scope = SearchScope.Movies),
            onScopeChange = { selected += it }
        )
        composeRule.onNodeWithTag("search-scope-all").assertDoesNotExist()
        composeRule.onNodeWithTag("search-scope-menu")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithTag("search-scope-option-people")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SearchScope.People), selected)
    }

    @Test
    fun `results render suggestion count artwork hierarchy items and people`() {
        var openedItems = mutableListOf<String>()
        var openedShows = mutableListOf<String>()
        var openedPeople = mutableListOf<Pair<String, String>>()
        var suggestions = mutableListOf<String>()
        setSearch(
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
                            subtitle = context.getString(R.string.search_creditCount, 4L)
                        )
                    ),
                    suggestion = "arrivals",
                    total = 3
                )
            ),
            onSuggestionClick = { suggestions += it },
            onOpenItem = { openedItems += it },
            onOpenShow = { openedShows += it },
            onOpenPerson = { id, name -> openedPeople += id to name }
        )

        composeRule.onNodeWithText(context.getString(R.string.search_suggestion, "arrivals"))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(hasClickAction())
            .performClick()
        assertEquals(listOf("arrivals"), suggestions)
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 3))
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithTag("search-media-heading")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("search-people-heading")
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.search_items)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.search_people)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed()
        composeRule.onAllNodesWithTag("search-result-card").assertCountEquals(2)
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_kindMovie))
            .assertIsDisplayed()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_kindTv))
            .assertIsDisplayed()
        composeRule.onNodeWithText("2020, 8 episodes").assertIsDisplayed()
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
            .assert(hasClickAction())
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.search_creditCount, 4L))
            .assertIsDisplayed()

        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("The Show").performClick()
        composeRule.onNodeWithText("Jane Doe").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        assertEquals(listOf("show-1"), openedShows)
        assertEquals(listOf("person-1" to "Jane Doe"), openedPeople)
    }

    @Test
    fun `person results stay read-only when no person destination is supplied`() {
        setSearch(
            state = SearchUiState(
                query = "jane",
                result = SearchResultState.Success(
                    query = "jane",
                    people = listOf(PersonUi("person-1", "Jane Doe")),
                    total = 1
                )
            ),
            onOpenPerson = null
        )
        composeRule.onNodeWithText("Jane Doe")
            .assertIsDisplayed()
            .assert(hasClickAction().not())
    }

    @Test
    fun `scope results show only people for people scope and ignore media`() {
        var openedPeople = mutableListOf<Pair<String, String>>()
        setSearch(
            state = SearchUiState(
                query = "jane",
                scope = SearchScope.People,
                result = SearchResultState.Success(
                    query = "jane",
                    items = listOf(
                        DiscoveryEntryUi("movie-1", DiscoveryEntryKind.Item, "Arrival")
                    ),
                    people = listOf(
                        PersonUi("person-1", "Jane Doe", "Credits: 4")
                    ),
                    total = 1
                )
            ),
            onOpenPerson = { id, name -> openedPeople += id to name }
        )
        composeRule.onAllNodesWithText("Arrival").assertCountEquals(0)
        composeRule.onNodeWithTag("search-people-heading").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Jane Doe").performClick()
        assertEquals(listOf("person-1" to "Jane Doe"), openedPeople)
        composeRule.onNodeWithTag("search-load-more").assertDoesNotExist()
    }

    @Test
    fun `people only all results explain no media and offer people scope`() {
        var scopes = mutableListOf<SearchScope>()
        setSearch(
            state = SearchUiState(
                query = "jane",
                result = SearchResultState.Success(
                    query = "jane",
                    people = listOf(PersonUi("person-1", "Jane Doe")),
                    total = 1
                )
            ),
            onScopeChange = { scopes += it }
        )
        composeRule.onNodeWithText(context.getString(R.string.search_noMediaFoundTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_noMediaFoundOne))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_viewPeople))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf(SearchScope.People), scopes)
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
    }

    @Test
    fun `tab empty states offer show all results and suggestion`() {
        var scopes = mutableListOf<SearchScope>()
        var suggestions = mutableListOf<String>()
        setSearch(
            state = SearchUiState(
                query = "zzz",
                scope = SearchScope.Movies,
                result = SearchResultState.Success(
                    query = "zzz",
                    suggestion = "zulu",
                    total = 0
                )
            ),
            onSuggestionClick = { suggestions += it },
            onScopeChange = { scopes += it }
        )
        composeRule.onNodeWithText(
            context.getString(R.string.search_tabEmptyTitle, "Movies")
        ).assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithText(context.getString(R.string.search_tabEmptyBody))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_suggestion, "zulu"))
            .performClick()
        assertEquals(listOf("zulu"), suggestions)
        composeRule.onNodeWithText(context.getString(R.string.search_showAllResults))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf(SearchScope.All), scopes)
    }

    @Test
    fun `people tab empty explains media exists and offers show all`() {
        var scopes = mutableListOf<SearchScope>()
        setSearch(
            state = SearchUiState(
                query = "arrival",
                scope = SearchScope.People,
                result = SearchResultState.Success(
                    query = "arrival",
                    items = listOf(
                        DiscoveryEntryUi("movie-1", DiscoveryEntryKind.Item, "Arrival")
                    ),
                    total = 1
                )
            ),
            onScopeChange = { scopes += it }
        )
        composeRule.onNodeWithText(
            context.getString(R.string.search_tabEmptyTitle, "People")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_showAllResults))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SearchScope.All), scopes)
    }

    @Test
    fun `filtered empty yet keeps suggestion and load more actionable`() {
        var loadMores = 0
        setSearch(
            state = SearchUiState(
                query = "arrival",
                scope = SearchScope.Movies,
                result = SearchResultState.Success(
                    query = "arrival",
                    suggestion = "arrivals",
                    total = 45,
                    nextOffset = 20,
                    hasMore = true
                )
            ),
            onLoadMore = { loadMores += 1 }
        )
        composeRule.onNodeWithText(
            context.getString(R.string.search_tabEmptyYetTitle, "Movies")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_tabEmptyYetBody))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_suggestion, "arrivals"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, loadMores)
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

        composeRule.onNodeWithTag("search-load-more")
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
        composeRule.onNodeWithTag("search-load-more").assertDoesNotExist()
    }

    @Test
    fun `empty results use submitted query suggestion and no fake actions`() {
        var suggestions = mutableListOf<String>()
        setSearch(
            state = SearchUiState(
                query = "different unsubmitted text",
                result = SearchResultState.Success(
                    query = "zzz",
                    suggestion = "zulu",
                    items = emptyList(),
                    people = emptyList()
                )
            ),
            onSuggestionClick = { suggestions += it }
        )

        composeRule.onNodeWithText(context.getString(R.string.search_noResultsTitle))
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithText(
            context.getString(R.string.search_noResultsMessage, "zzz")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.search_noResultsMessage, "different unsubmitted text")
        ).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.search_suggestion, "zulu"))
            .performClick()
        assertEquals(listOf("zulu"), suggestions)
    }

    @Test
    fun `duplicate result states render without lazy key collisions`() {
        val duplicate = DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
        val person = PersonUi("p1", "Jane Doe")
        setSearch(
            state = SearchUiState(
                query = "dup",
                result = SearchResultState.Success(
                    query = "dup",
                    items = listOf(duplicate, duplicate),
                    people = listOf(person, person),
                    total = 4
                )
            )
        )

        composeRule.onAllNodesWithText("Arrival").assertCountEquals(2)
        composeRule.onAllNodesWithText("Jane Doe").assertCountEquals(2)
    }

    @Test
    fun `error state renders localized message retry and back`() {
        var retries = 0
        var backs = 0
        val message = context.getString(R.string.errors_offline)
        setSearch(
            state = SearchUiState(
                query = "arrival",
                result = SearchResultState.Error(
                    query = "arrival",
                    message = message
                )
            ),
            onRetry = { retries += 1 },
            onBack = { backs += 1 }
        )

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
    fun `all scope shows people immediately while media keeps paging`() {
        var loadMores = 0
        setSearch(
            state = SearchUiState(
                query = "track",
                result = SearchResultState.Success(
                    query = "track",
                    people = listOf(PersonUi("person-1", "Jane Doe")),
                    suggestion = "tracks",
                    total = 60,
                    nextOffset = 20,
                    hasMore = true
                )
            ),
            onLoadMore = { loadMores += 1 }
        )

        composeRule.onNodeWithText("Jane Doe")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.search_noMediaFoundTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.search_resultCountShown, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("search-load-more")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, loadMores)
    }

    @Test
    fun `clear and new query reset result scroll to top with a new opaque identity`() {
        var state by mutableStateOf(pagedState("Old", 1L))
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = state,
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
        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText("Old result 40"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Old result 40").assertIsDisplayed()

        state = SearchUiState(query = "", result = SearchResultState.Idle)
        composeRule.waitForIdle()
        state = SearchUiState(query = "new", result = SearchResultState.Idle)
        composeRule.waitForIdle()
        state = pagedState("New", 2L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("New result 1").assertIsDisplayed()
        composeRule.onNodeWithText("New result 40").assertDoesNotExist()
    }

    @Test
    fun `same opaque result identity restores scroll without persisting query`() {
        val state = pagedState("Restored", 7L)
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            MarinerTheme {
                SearchScreen(
                    state = state,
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
        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText("Restored result 30"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Restored result 30").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Restored result 30").assertIsDisplayed()
        composeRule.onNodeWithText("Restored result 1").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2000dp", fontScale = 1.3f)
    fun `arabic rtl renders localized search strings without english labels`() {
        setSearch(
            state = SearchUiState(
                query = "arrival",
                result = SearchResultState.Success(
                    query = "arrival",
                    items = listOf(
                        DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                    ),
                    people = listOf(
                        PersonUi(
                            "p1",
                            "Jane Doe",
                            context.getString(R.string.search_creditCount, 4L)
                        )
                    ),
                    suggestion = "arrivals",
                    total = 1
                )
            )
        )

        composeRule.onNode(titleMatcher()).assertIsDisplayed()
        composeRule.onNodeWithTag("search-media-heading").assertIsDisplayed()
        composeRule.onNodeWithTag("search-people-heading").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 2))
            .assertIsDisplayed()
        composeRule.onNode(submitMatcher())
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("search-scope-all")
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
}
