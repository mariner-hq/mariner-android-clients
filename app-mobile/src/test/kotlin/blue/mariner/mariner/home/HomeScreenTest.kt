package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loading state exposes accessible progress and header`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_signOut))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_loading)).assertIsDisplayed()
    }

    @Test
    fun `error state shows plain message and retry action`() {
        var retries = 0
        val message = context.getString(R.string.errors_offline)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Error(message)),
                    onSignOut = {},
                    onRetry = { retries += 1 },
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `loaded state renders content sections, refresh, downloads, placeholders and sign out`() {
        var signOuts = 0
        var refreshes = 0
        var downloads = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(sampleContent())
                    ),
                    onSignOut = { signOuts += 1 },
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenDownloads = { downloads += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_featured)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_favorites)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_recentlyAdded))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_continueWatching))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_upNext)).assertDoesNotExist()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithText("Favorites Pick").assertIsDisplayed()
        composeRule.onNodeWithText("New Film").assertIsDisplayed()
        composeRule.onNodeWithText("My Movies").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_libraryTypeMovie))
            .assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(3)
        composeRule.onNodeWithText(context.getString(R.string.home_refresh))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, downloads)
        composeRule.onNodeWithText(context.getString(R.string.common_signOut))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, signOuts)
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(4)
    }

    @Test
    fun `libraries and targeted cards navigate to browse item show and search`() {
        var openedLibrary: HomeLibraryUi? = null
        var openedItem: String? = null
        var openedShow: String? = null
        var searches = 0
        val content = HomeContent(
            hasLibraries = true,
            libraries = listOf(
                HomeLibraryUi(
                    id = "lib-1",
                    name = "Cinema",
                    type = "movie",
                    typeLabel = context.getString(R.string.home_libraryTypeMovie),
                    itemCount = 5,
                    itemCountLabel = context.getString(R.string.common_itemCount, 5)
                )
            ),
            featured = listOf(
                HomeCard(
                    id = "movie-1",
                    title = "Arrival",
                    subtitle = "2016",
                    destination = HomeCardDestination.Item
                ),
                HomeCard(
                    id = "show-1",
                    title = "The Show",
                    subtitle = "2020",
                    destination = HomeCardDestination.Show
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loaded(content)),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {},
                    onOpenLibrary = { openedLibrary = it },
                    onOpenItem = { openedItem = it },
                    onOpenShow = { openedShow = it },
                    onSearch = { searches += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertIsDisplayed()
            .assert(
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                    SemanticsProperties.Heading
                )
            )
        composeRule.onNodeWithText(context.getString(R.string.home_search))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, searches)
        composeRule.onNodeWithText("Cinema")
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("lib-1", openedLibrary?.id)
        assertEquals("movie", openedLibrary?.type)
        assertEquals(5, openedLibrary?.itemCount)
        assertEquals(
            context.getString(R.string.common_itemCount, 5),
            openedLibrary?.itemCountLabel
        )
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("The Show").performClick()
        assertEquals("movie-1", openedItem)
        assertEquals("show-1", openedShow)
    }

    @Test
    fun `cards render localized season episode labels and progress percentage`() {
        val content = HomeContent(
            hasLibraries = true,
            featured = listOf(
                HomeCard(
                    id = "m1",
                    title = "Episode Card",
                    seasonNumber = 2,
                    episodeNumber = 3,
                    progress = 0.5f
                ),
                HomeCard(
                    id = "m2",
                    title = "Episode Only",
                    episodeNumber = 4,
                    progress = 0.75f
                ),
                HomeCard(
                    id = "m3",
                    title = "Season Only",
                    seasonNumber = 5
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loaded(content)),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(
            context.getString(R.string.home_seasonEpisode, 2, 3)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.home_progressPercentage, 50)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.home_episode, 4)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.home_progressPercentage, 75)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.home_season, 5)
        ).assertIsDisplayed()
    }

    @Test
    fun `refresh state and refresh error preserve loaded rows and retry refresh`() {
        var refreshes = 0
        var retries = 0
        val content = sampleContent()
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            content = content,
                            isRefreshing = false,
                            refreshError = context.getString(R.string.home_refreshFailed)
                        )
                    ),
                    onSignOut = {},
                    onRetry = { retries += 1 },
                    onRefresh = { refreshes += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_refreshFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_refresh))
            .assertIsEnabled()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        assertEquals(0, retries)
    }

    @Test
    fun `refreshing state exposes loading content description`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content = sampleContent(), isRefreshing = true)
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_loadingAccessibility)
        ).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_refresh))
            .assertIsNotEnabled()
    }

    @Test
    fun `loaded state exposes heading and progress semantics`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(sampleContent())
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_featured))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText(context.getString(R.string.home_recentlyAdded))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_progressPercentage, 50)
        ).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
    }

    @Test
    fun `artwork cards keep the placeholder without announcing missing artwork`() {
        val content = HomeContent(
            hasLibraries = true,
            featured = listOf(
                HomeCard(id = "m1", title = "With Art", hasArtwork = true),
                HomeCard(id = "m2", title = "No Art", hasArtwork = false)
            )
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loaded(content)),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("With Art").assertIsDisplayed()
        composeRule.onNodeWithText("No Art").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(1)
    }

    @Test
    fun `tv entries render localized episode count metadata`() {
        val content = HomeContent(
            hasLibraries = true,
            featured = listOf(
                HomeCard(id = "s1", title = "Series", episodeCount = 12)
            )
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loaded(content)),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_episodeCount, 12))
            .assertIsDisplayed()
    }

    @Test
    fun `empty state explains no libraries separately from empty libraries`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(hasLibraries = false)
                        )
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = { refreshes += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoLibraries))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_refresh))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `empty state for a server with libraries explains how to add media`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(HomeContent(hasLibraries = true))
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = { refreshes += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoItems))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    @Config(qualifiers = "w600dp-h1600dp", fontScale = 1.3f)
    fun `large font scale keeps home loaded content and refresh reachable`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(sampleContent())
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_featured)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_refresh))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.common_signOut))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic locale renders localized home strings instead of hardcoded text`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(sampleContent())
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_featured)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_refresh)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.home_seasonEpisode, 2, 3))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Home").assertDoesNotExist()
    }

    @Test
    fun `maintenance notice shows safe localized text and dismiss action`() {
        var dismissed = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {},
                    maintenanceNotice = notice,
                    onDismissMaintenanceNotice = { dismissed += 1 }
                )
            }
        }

        composeRule.onNodeWithText(notice).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismissed)
    }

    private fun sampleContent(): HomeContent = HomeContent(
        hasLibraries = true,
        featured = listOf(
            HomeCard(
                id = "m1",
                title = "Arrival",
                subtitle = "2016",
                progress = 0.5f,
                seasonNumber = 2,
                episodeNumber = 3
            )
        ),
        favorites = listOf(HomeCard(id = "m2", title = "Favorites Pick", subtitle = "2020")),
        recentlyAdded = listOf(
            HomeLibraryRowUi(
                libraryId = "lib-1",
                title = "My Movies",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                entries = listOf(HomeCard(id = "m4", title = "New Film", subtitle = "2025"))
            )
        )
    )
}
