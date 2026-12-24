package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.favorites.FavoritesScreen
import blue.mariner.mariner.favorites.FavoritesState
import blue.mariner.mariner.favorites.FavoritesUiState
import blue.mariner.mariner.people.PeopleControlUi
import blue.mariner.mariner.people.PeopleItemUi
import blue.mariner.mariner.people.PeopleScreen
import blue.mariner.mariner.people.PeopleSortDirection
import blue.mariner.mariner.people.PeopleSortOption
import blue.mariner.mariner.people.PeopleState
import blue.mariner.mariner.people.PeopleUiState
import blue.mariner.mariner.people.PersonCreditsState
import blue.mariner.mariner.people.PersonDetailScreen
import blue.mariner.mariner.people.PersonDetailUiState
import blue.mariner.mariner.people.PersonRecordState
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
class DiscoveryListingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun queryWithFilter(layout: DiscoveryLayout): DiscoveryQueryUi = DiscoveryQueryUi(
        filter = DiscoveryFilterUi(
            chips = listOf(DiscoveryFilterChip("node-1", "Title contains Arrival")),
            appliedCount = 1
        ),
        sort = DiscoverySortDraft.fromTokens(listOf("rating_desc"), "title_asc"),
        layout = layout
    )

    @Test
    fun `browse exposes filter sort chips layout toggle and filtered empty state`() {
        var filters = 0
        var cleared = 0
        var removed: String? = null
        var layout: DiscoveryLayout? = null
        var query by mutableStateOf(queryWithFilter(DiscoveryLayout.Grid))
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = emptyList(),
                            total = 0,
                            nextOffset = 0,
                            hasMore = false
                        ),
                        query = query
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onOpenFilters = { filters += 1 },
                    onClearFilters = { cleared += 1 },
                    onRemoveFilterChip = { removed = it },
                    onLayoutChange = {
                        layout = it
                        query = query.copy(layout = it)
                    }
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_filtersWithCount, 1)
        )
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, filters)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Title contains Arrival").assertIsDisplayed().performClick()
        assertEquals("node-1", removed)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .performClick()
        assertEquals(DiscoveryLayout.List, layout)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.browse_noMatchesTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_noMatchesMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters)).performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun `browse error with active filter and sort exposes recovery controls and reset`() {
        var filters = 0
        var resets = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Error(context.getString(R.string.errors_invalidQuery)),
                        query = queryWithFilter(DiscoveryLayout.Grid)
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onOpenFilters = { filters += 1 },
                    onClearFilters = { resets += 100 },
                    onResetQuery = { resets += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.errors_invalidQuery))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_filtersWithCount, 1)
        )
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, filters)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Title contains Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, resets)
    }

    @Test
    fun `favorites error with active filter exposes recovery controls and reset`() {
        var resets = 0
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = FavoritesState.Error(
                            context.getString(R.string.errors_invalidQuery)
                        ),
                        query = queryWithFilter(DiscoveryLayout.List)
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = {},
                    onResetQuery = { resets += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.favorites_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_filtersWithCount, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_sort)).assertIsDisplayed()
        composeRule.onNodeWithText("Title contains Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, resets)
    }

    @Test
    fun `person detail failed with active filter exposes recovery controls and reset`() {
        var resets = 0
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Error("Offline"),
                        credits = PersonCreditsState.Error("Offline"),
                        query = queryWithFilter(DiscoveryLayout.List)
                    ),
                    fallbackName = "Jane Doe",
                    onBack = {},
                    onRetryAll = {},
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onResetQuery = { resets += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.people_detailCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_filtersWithCount, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_sort)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, resets)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.8f)
    fun `arabic rtl large font keeps browse query controls and first result reachable`() {
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            total = 1,
                            nextOffset = 1,
                            hasMore = false
                        ),
                        query = queryWithFilter(DiscoveryLayout.List)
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
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_filtersWithCount, 1)
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("browse-list").performScrollToNode(hasText("Arrival"))
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.8f)
    fun `arabic rtl large font keeps favorites query controls and first result reachable`() {
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = FavoritesState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival",
                                    subtitle = "2016"
                                )
                            ),
                            total = 1
                        ),
                        query = queryWithFilter(DiscoveryLayout.List)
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
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(
                hasText(context.getString(R.string.browse_filtersWithCount, 1))
            )
        composeRule.onNodeWithText(context.getString(R.string.browse_filtersWithCount, 1))
            .assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Arrival"))
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
    }

    @Test
    fun `browse open filter sheet shows validation and disables apply`() {
        var applied: DiscoverySortDraft? = null
        var filters = 0
        val initial = DiscoveryFilterDraft.empty()
        val activeDraft = initial.addClause(initial.root.id)
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            total = 1,
                            nextOffset = 1,
                            hasMore = false
                        ),
                        query = DiscoveryQueryUi(
                            filter = DiscoveryFilterUi(
                                sheetDraft = activeDraft,
                                sheetIssues = activeDraft.validationIssues(),
                                appliedCount = 0
                            )
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onOpenFilters = { filters += 1 },
                    onApplySort = { applied = it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_apply))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.common_close))
            .assertIsDisplayed()
        assertEquals(0, filters)
    }

    @Test
    fun `browse sort button opens sort sheet and applies ordered sorts`() {
        var applied: DiscoverySortDraft? = null
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            total = 1,
                            nextOffset = 1,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onApplySort = { applied = it }
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_sortPrimary))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_sortAddTiebreaker))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply)).performClick()
        assertEquals(listOf("title_asc", "year_desc"), applied?.tokens)
    }

    @Test
    fun `browse empty library stays distinct from filtered empty result`() {
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = emptyList(),
                            total = 0,
                            nextOffset = 0,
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
        composeRule.onNodeWithText(context.getString(R.string.browse_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_noMatchesTitle))
            .assertDoesNotExist()
    }

    @Test
    fun `favorites shows filtered empty state controls and grid remove action`() {
        var cleared = 0
        var removed: String? = null
        var layout: DiscoveryLayout? = null
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = FavoritesState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival",
                                    subtitle = "2016"
                                )
                            ),
                            total = 1
                        ),
                        query = queryWithFilter(DiscoveryLayout.Grid)
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = { removed = it },
                    onClearFilters = { cleared += 1 },
                    onLayoutChange = { layout = it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.favorites_noMatchesTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText("Title contains Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.favorites_removeDescription, "Arrival")
        ).performClick()
        assertEquals("m1", removed)
        composeRule.onNodeWithText(context.getString(R.string.browse_gridView))
            .assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearAll)).performClick()
        assertEquals(1, cleared)
        composeRule.onNodeWithText(context.getString(R.string.browse_listView)).performClick()
        assertEquals(DiscoveryLayout.List, layout)
    }

    @Test
    fun `favorites filtered empty shows no matches while unfiltered empty explains favorites`() {
        var cleared = 0
        composeRule.setContent {
            MarinerTheme {
                FavoritesScreen(
                    state = FavoritesUiState(
                        state = FavoritesState.Loaded(entries = emptyList(), total = 0),
                        query = queryWithFilter(DiscoveryLayout.List)
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onRemove = {},
                    onClearFilters = { cleared += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.favorites_noMatchesTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.favorites_noMatchesMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters)).performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun `person detail credits show filter sort layout controls and filtered empty state`() {
        var cleared = 0
        var filters = 0
        var layout: DiscoveryLayout? = null
        var query by mutableStateOf(queryWithFilter(DiscoveryLayout.List))
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Loaded(
                            PeopleItemUi(
                                id = "p1",
                                name = "Jane Doe",
                                initials = "JD",
                                creditCount = 1,
                                creditCountLabel = context.getString(
                                    R.string.people_creditCount,
                                    1L
                                )
                            )
                        ),
                        credits = PersonCreditsState.Loaded(
                            entries = emptyList(),
                            total = 0
                        ),
                        query = query
                    ),
                    fallbackName = "Jane Doe",
                    onBack = {},
                    onRetryAll = {},
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onOpenFilters = { filters += 1 },
                    onClearFilters = { cleared += 1 },
                    onLayoutChange = {
                        layout = it
                        query = query.copy(layout = it)
                    }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_filtersWithCount, 1))
            .performClick()
        assertEquals(1, filters)
        composeRule.onNodeWithText(context.getString(R.string.people_detailNoMatchesTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailNoMatchesMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailEndOfList))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters)).performClick()
        assertEquals(1, cleared)
        composeRule.onNodeWithText(context.getString(R.string.browse_gridView)).performClick()
        assertEquals(DiscoveryLayout.Grid, layout)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.browse_gridView))
            .assertIsSelected()
    }

    @Test
    fun `people controls reflect state and dispatch sort direction role changes`() {
        var sort: PeopleSortOption? = null
        var direction: PeopleSortDirection? = null
        var input: String? = null
        var applied = 0
        var cleared = 0
        var controls by mutableStateOf(PeopleControlUi())
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(
                        state = PeopleState.Loaded(
                            people = listOf(
                                PeopleItemUi(
                                    id = "p1",
                                    name = "Jane Doe",
                                    initials = "JD",
                                    creditCount = 1,
                                    creditCountLabel = context.getString(
                                        R.string.people_creditCount,
                                        1L
                                    )
                                )
                            ),
                            total = 1
                        ),
                        controls = controls
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { _, _ -> },
                    onSortChange = {
                        sort = it
                        controls = controls.withSort(it)
                    },
                    onDirectionChange = {
                        direction = it
                        controls = controls.withDirection(it)
                    },
                    onRoleInputChange = {
                        input = it
                        controls = controls.copy(roleInput = it)
                    },
                    onApplyRoles = {
                        applied += 1
                        controls = controls.applyRoles()
                    },
                    onClearRoles = {
                        cleared += 1
                        controls = controls.clearRoles()
                    }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.people_sortCredits))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.people_sortName)).performClick()
        assertEquals(PeopleSortOption.Name, sort)
        composeRule.onNodeWithText(context.getString(R.string.people_directionDesc))
            .performClick()
        assertEquals(PeopleSortDirection.Desc, direction)
        composeRule.onNodeWithText(context.getString(R.string.people_directionDesc))
            .assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.people_roleFilterGuidance))
            .assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput(" actor, director ")
        assertEquals(" actor, director ", input)
        composeRule.onNodeWithText(context.getString(R.string.people_applyRoles))
            .performClick()
        assertEquals(1, applied)
        composeRule.onNodeWithText(context.getString(R.string.people_clearRoles))
            .performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun `people recent sort disables direction and filtered empty offers clear`() {
        var cleared = 0
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(
                        state = PeopleState.Loaded(people = emptyList(), total = 0),
                        controls = PeopleControlUi(
                            sort = PeopleSortOption.Recent,
                            appliedRoles = listOf("actor"),
                            roleInput = "actor"
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { _, _ -> },
                    onClearRoles = { cleared += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.people_recentDirectionNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_directionAsc))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.people_directionDesc))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.people_noMatchesTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_noMatchesMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearFilters)).performClick()
        assertEquals(1, cleared)
    }
}
