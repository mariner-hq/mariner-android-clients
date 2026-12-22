package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
class HomeDiscoveryEntriesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `discovery entries render and invoke all navigation callbacks`() {
        var favorites = 0
        var collections = 0
        var playlists = 0
        var genres = 0
        var people = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onSignOut = {},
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
            R.string.favorites_title,
            R.string.collections_title,
            R.string.smartPlaylists_title,
            R.string.genres_title,
            R.string.people_title
        )
        entries.forEach { res ->
            composeRule.onNodeWithText(context.getString(res))
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .performClick()
        }
        assertEquals(1, favorites)
        assertEquals(1, collections)
        assertEquals(1, playlists)
        assertEquals(1, genres)
        assertEquals(1, people)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic large font keeps localization entries reachable`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex", state = HomeState.Loading),
                    onSignOut = {},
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

        listOf(
            R.string.favorites_title,
            R.string.collections_title,
            R.string.smartPlaylists_title,
            R.string.genres_title,
            R.string.people_title
        ).forEach { res ->
            composeRule.onNode(hasText(context.getString(res)))
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.onNodeWithText("Favorites").assertDoesNotExist()
    }
}
