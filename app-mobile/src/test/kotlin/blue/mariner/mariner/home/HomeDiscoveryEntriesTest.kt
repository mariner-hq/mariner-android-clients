package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class HomeDiscoveryEntriesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `discovery entries in more sheet invoke all navigation callbacks`() {
        var favorites = 0
        var collections = 0
        var playlists = 0
        var genres = 0
        var people = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = {},
                    onOpenFavorites = { favorites += 1 },
                    onOpenCollections = { collections += 1 },
                    onOpenSmartPlaylists = { playlists += 1 },
                    onOpenGenres = { genres += 1 },
                    onOpenPeople = { people += 1 }
                )
            }
        }

        val entries = listOf(
            R.string.home_openFavorites to R.string.favorites_title,
            R.string.home_openCollections to R.string.collections_title,
            R.string.home_openSmartPlaylists to R.string.smartPlaylists_title,
            R.string.home_openGenres to R.string.genres_title,
            R.string.home_openPeople to R.string.people_title
        )
        entries.forEach { (descriptionRes, labelRes) ->
            composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
                .performClick()
            composeRule.onNodeWithText(context.getString(labelRes))
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            composeRule.onNodeWithContentDescription(context.getString(descriptionRes))
                .assertIsDisplayed()
                .performClick()
            composeRule.onNodeWithText("Alex").assertDoesNotExist()
        }
        assertEquals(1, favorites)
        assertEquals(1, collections)
        assertEquals(1, playlists)
        assertEquals(1, genres)
        assertEquals(1, people)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic large font keeps localization entries reachable in scrollable sheet`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onRetry = {},
                    onRefresh = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        listOf(
            R.string.favorites_title,
            R.string.collections_title,
            R.string.smartPlaylists_title,
            R.string.genres_title,
            R.string.people_title
        ).forEach { res ->
            composeRule.onNodeWithText(context.getString(res))
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.onNodeWithText("Favorites").assertDoesNotExist()
    }
}
