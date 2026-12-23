package blue.mariner.mariner.home

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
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
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class HomeMoreSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `more sheet shows display name and grouped actions dismiss before callbacks`() {
        var downloads = 0
        var favorites = 0
        var collections = 0
        var playlists = 0
        var genres = 0
        var people = 0
        var parties = 0
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(loadedHome())
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenDownloads = { downloads += 1 },
                    onOpenParties = { parties += 1 },
                    onOpenFavorites = { favorites += 1 },
                    onOpenCollections = { collections += 1 },
                    onOpenSmartPlaylists = { playlists += 1 },
                    onOpenGenres = { genres += 1 },
                    onOpenPeople = { people += 1 }
                )
            }
        }

        val actions = listOf(
            Triple(R.string.home_downloadsDescription, R.string.home_downloads, "downloads"),
            Triple(R.string.home_openFavorites, R.string.favorites_title, "favorites"),
            Triple(R.string.home_openCollections, R.string.collections_title, "collections"),
            Triple(
                R.string.home_openSmartPlaylists,
                R.string.smartPlaylists_title,
                "playlists"
            ),
            Triple(R.string.home_openGenres, R.string.genres_title, "genres"),
            Triple(R.string.home_openPeople, R.string.people_title, "people"),
            Triple(R.string.party_openParties, R.string.party_watchTogether, "parties"),
            Triple(R.string.home_refreshDescription, R.string.home_refresh, "refresh")
        )
        actions.forEach { (descriptionRes, labelRes, _) ->
            composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
                .performClick()
            composeRule.onNodeWithText("Alex").assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.home_offline))
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.home_discover))
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.home_actions))
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(labelRes))
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            composeRule.onNodeWithContentDescription(
                context.getString(labelRes),
                substring = true,
                ignoreCase = true
            ).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithContentDescription(
                context.getString(descriptionRes),
                substring = true
            ).performScrollTo()
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            composeRule.onNodeWithText("Alex").assertDoesNotExist()
        }
        assertEquals(1, downloads)
        assertEquals(1, favorites)
        assertEquals(1, collections)
        assertEquals(1, playlists)
        assertEquals(1, genres)
        assertEquals(1, people)
        assertEquals(1, parties)
        assertEquals(1, refreshes)
    }

    @Test
    fun `optional callbacks hide entries and close button dismisses sheet`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        listOf(
            R.string.home_downloadsDescription,
            R.string.party_openParties,
            R.string.home_refreshDescription
        ).forEach { res ->
            composeRule.onNodeWithContentDescription(
                context.getString(res),
                substring = true
            ).performScrollTo()
                .assertIsDisplayed()
        }
        listOf(
            R.string.home_openFavorites,
            R.string.home_openCollections,
            R.string.home_openSmartPlaylists,
            R.string.home_openGenres,
            R.string.home_openPeople
        ).forEach { res ->
            composeRule.onNodeWithContentDescription(context.getString(res))
                .assertDoesNotExist()
        }
        composeRule.onNodeWithText(context.getString(R.string.home_discover))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_close))
            .performClick()
        composeRule.onNodeWithText("Alex").assertDoesNotExist()
    }

    @Test
    fun `system back dismisses more sheet`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.waitForIdle()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Alex").assertDoesNotExist()
    }

    @Test
    fun `tapping outside more sheet dismisses it`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNode(isDialog())
            .performTouchInput { click(Offset(10f, 10f)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Alex").assertDoesNotExist()
    }

    private fun loadedHome(): HomeContent = HomeContent(
        hasLibraries = true,
        libraries = listOf(
            HomeLibraryUi(
                id = "lib-1",
                name = "Movies",
                type = "movie",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                itemCount = 1,
                itemCountLabel = context.getString(R.string.common_itemCount, 1)
            )
        )
    )

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `landscape large type keeps long display name and all more actions reachable`() {
        val displayName = "Alexandria Montgomery-Fitzgerald Long Profile Name"
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = displayName,
                        state = HomeState.Loaded(loadedHome())
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenDownloads = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.home_more))
            .assert(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            )
        composeRule.onNodeWithText(displayName)
            .performScrollTo()
            .assertIsDisplayed()
        listOf(
            R.string.home_downloadsDescription,
            R.string.home_openFavorites,
            R.string.home_openCollections,
            R.string.home_openSmartPlaylists,
            R.string.home_openGenres,
            R.string.home_openPeople,
            R.string.party_openParties,
            R.string.home_refreshDescription
        ).forEach { descriptionRes ->
            composeRule.onNodeWithContentDescription(
                context.getString(descriptionRes),
                substring = true
            ).performScrollTo()
                .assertIsDisplayed()
                .assertIsEnabled()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.onNodeWithText(context.getString(R.string.home_more)).assertIsDisplayed()
        composeRule.onNodeWithText(displayName).assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_close))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(displayName).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.3f)
    fun `compact more sheet exposes pane title menus and reachable text`() {
        val displayName = "Alexandria Long Profile Name"
        var downloads = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = displayName,
                        state = HomeState.Loaded(loadedHome())
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenDownloads = { downloads += 1 },
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithTag("home-more-sheet")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.PaneTitle,
                    context.getString(R.string.home_more)
                )
            )
        composeRule.onNodeWithText(displayName).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_downloads))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, downloads)
        composeRule.onNodeWithText(displayName).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `loading home disables more refresh to prevent duplicate requests`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = { refreshes += 1 }
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        val refresh = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        )
        refresh.performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals(0, refreshes)
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp", fontScale = 1.3f)
    fun `more sheet keeps dismiss reachable after scrolling and ignores inside taps`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = {},
                    onOpenDownloads = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithText("Alex").performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_close))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("Alex").assertDoesNotExist()
    }
}
