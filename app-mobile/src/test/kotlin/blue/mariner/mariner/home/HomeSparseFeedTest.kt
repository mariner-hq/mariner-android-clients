package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.party.samplePartySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class HomeSparseFeedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = HomeContentMapper(context)

    @Test
    fun `libraries only feed shows localized guidance and keeps covers refresh and maintenance`() {
        val content = librariesOnlyContent()
        var openedLibrary: HomeLibraryUi? = null
        var refreshes = 0
        var dismissals = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content)
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenLibrary = { openedLibrary = it },
                    maintenanceNotice = notice,
                    onDismissMaintenanceNotice = { dismissals += 1 }
                )
            }
        }

        assertTrue(content.isEmpty)
        assertTrue(content.hasLibraries)
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.common_itemCount, 28),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.browse_showCount, 6),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoItems))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("home-library-cover")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("lib-movies", openedLibrary?.id)
        assertEquals("movie", openedLibrary?.type)
        assertEquals(28, openedLibrary?.itemCount)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismissals)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp")
    fun `libraries only guidance is localized in Arabic`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(librariesOnlyContent())
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText("No highlights yet").assertDoesNotExist()
        composeRule.onNodeWithText("Nothing to watch yet").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertIsDisplayed()
    }

    @Test
    fun `empty media with active party avoids nothing to watch claim`() {
        val room = samplePartySummary(
            state = PartyState.Live,
            seatCount = 2,
            creatorName = "Alex"
        )
        var openedParty: String? = null
        val content = mapper.map(HomeResponse())
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content),
                        partySpotlight = room
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenParty = { openedParty = it }
                )
            }
        }

        assertTrue(content.isEmpty)
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoLibraries))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals("party-1", openedParty)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `portrait libraries only feed with active party shows guidance party and library covers`() {
        val room = samplePartySummary(
            state = PartyState.Live,
            seatCount = 2,
            creatorName = "Alex"
        )
        val content = librariesOnlyContent()
        var openedLibrary: HomeLibraryUi? = null
        var openedParty: String? = null
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content),
                        partySpotlight = room
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenLibrary = { openedLibrary = it },
                    onOpenParty = { openedParty = it }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoItems))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("home-library-cover")[0]
            .assertIsDisplayed()
            .performClick()
        assertEquals("lib-movies", openedLibrary?.id)
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals("party-1", openedParty)
    }

    @Test
    fun `positive library counts without rows with active party stay truthful`() {
        val room = samplePartySummary(
            state = PartyState.Live,
            seatCount = 2,
            creatorName = "Alex"
        )
        val content = librariesOnlyContent()
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content),
                        partySpotlight = room
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        assertTrue(content.isEmpty)
        assertTrue(content.libraries.all { it.itemCount > 0 })
        assertTrue(content.recentlyAdded.isEmpty())
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.common_itemCount, 28),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.browse_showCount, 6),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoItems))
            .assertDoesNotExist()
    }

    private fun librariesOnlyContent(): HomeContent = mapper.map(
        HomeResponse(
            libraries = listOf(
                MediaLibrary(id = "lib-movies", name = "Movies", type = "movie", itemCount = 28),
                MediaLibrary(id = "lib-series", name = "Series", type = "tv", itemCount = 6)
            ),
            recentlyAdded = listOf(
                HomeLibraryRow(
                    library = MediaLibrary(
                        id = "lib-movies",
                        name = "Movies",
                        type = "movie",
                        itemCount = 28
                    ),
                    recentlyAdded = emptyList()
                )
            )
        )
    )
}
