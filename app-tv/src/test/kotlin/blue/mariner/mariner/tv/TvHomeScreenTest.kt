package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_DETAILS_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_REFRESH_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_SIGNED_IN_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import org.junit.After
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
@Config(qualifiers = "w1280dp-h720dp")
class TvHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
        MarinerThemeRuntime.reset()
    }

    private fun loadedState(): TvHomeUiState {
        val mapper = TvHomeMapper(context, TvDiscoveryMapper(context))
        return TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(mapper.map(sampleTvHome()))
        )
    }

    private fun press(title: String, key: Key) {
        composeRule.onNodeWithText(title).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    @Test
    fun `loaded home shows cinematic hero rows cards and opens destinations`() {
        val openedItems = mutableListOf<String>()
        val openedShows = mutableListOf<String>()
        val plays = mutableListOf<Pair<String, String>>()
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = loadedState(),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = { openedItems += it },
                    onOpenShow = { openedShows += it },
                    onPlay = { id, title -> plays += id to title }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .assertIsDisplayed()
            .assertContentDescriptionEquals(context.getString(R.string.tvShell_signedInAs, "Alex"))
        composeRule.onNodeWithText("Alex", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_continueWatching))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Continue Movie").assertIsDisplayed()
        composeRule.onNodeWithText("30% watched").assertIsDisplayed()
        composeRule.onNodeWithText("2 min left").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume))
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .assertIsDisplayed()
            .assertContentDescriptionEquals(context.getString(R.string.tvCommon_refresh))
        composeRule.onNodeWithText(context.getString(R.string.tvHome_featured))
            .assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.tvCommon_noArtwork)
        ).fetchSemanticsNodes().let { states ->
            assertTrue(states.isNotEmpty())
        }

        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).performClick()
        assertEquals(listOf("item-c1" to "Continue Movie"), plays)
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).performClick()
        assertEquals(listOf("item-c1"), openedItems)
        composeRule.onNodeWithText("The Show").performClick()
        assertEquals(listOf("show-1"), openedShows)
        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_account))
            .assertDoesNotExist()
    }

    @Test
    fun `dpad traverses hero actions shelves and refresh deterministically`() {
        val plays = mutableListOf<Pair<String, String>>()
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = loadedState(),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onPlay = { id, title -> plays += id to title }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()

        press(context.getString(R.string.tvHome_resume), Key.DirectionRight)
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()
        press(context.getString(R.string.tvHome_details), Key.DirectionLeft)
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()

        press(context.getString(R.string.tvHome_resume), Key.DirectionDown)
        composeRule.onNodeWithText("The Show").assertIsFocused()
        press("The Show", Key.DirectionDown)
        composeRule.onNodeWithText("Next Episode").assertIsFocused()
        press("Next Episode", Key.DirectionUp)
        composeRule.onNodeWithText("The Show").assertIsFocused()
        press("The Show", Key.DirectionUp)
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()

        press(context.getString(R.string.tvHome_resume), Key.DirectionUp)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()

        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals(listOf("item-c1" to "Continue Movie"), plays)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1280dp-h720dp")
    fun `rtl large text mirrors hero action traversal and keeps first shelf reachable`() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 1.5f)
            ) {
                MarinerTheme {
                    TvHomeScreen(
                        state = TvHomeUiState(
                            displayName = "أليكس",
                            state = previewSpotlightState().state as TvHomeState.Loaded
                        ),
                        onRetry = {},
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionLeft)
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()
        press(context.getString(R.string.tvHome_details), Key.DirectionRight)
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionDown)
        composeRule.onNodeWithText("The Show").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `featured show spotlight focuses details only and opens show route`() {
        val openedShows = mutableListOf<String>()
        val spotlight = TvHomeSpotlightUi(
            id = "show-1",
            title = "The Show",
            kind = TvEntryKind.Show,
            source = TvHomeSpotlightSource.Featured,
            metadata = "2020, Episodes: 8"
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(
                            TvHomeContentUi(
                                spotlight = spotlight,
                                rows = listOf(
                                    TvHomeRowUi(
                                        key = "featured",
                                        title = "Featured",
                                        cards = listOf(
                                            TvHomeCardUi(
                                                id = "item-1",
                                                title = "Arrival",
                                                kind = TvEntryKind.Item
                                            )
                                        )
                                    )
                                ),
                                hasLibraries = true
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = { openedShows += it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithText("The Show").assertIsDisplayed()
        composeRule.onNodeWithText("2020, Episodes: 8").assertIsDisplayed()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).performClick()
        assertEquals(listOf("show-1"), openedShows)
    }

    @Test
    fun `featured item spotlight uses play action and item details route`() {
        val plays = mutableListOf<Pair<String, String>>()
        val openedItems = mutableListOf<String>()
        val spotlight = TvHomeSpotlightUi(
            id = "item-9",
            title = "Arrival",
            kind = TvEntryKind.Item,
            source = TvHomeSpotlightSource.Featured,
            metadata = "2016",
            playable = true
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(
                            TvHomeContentUi(spotlight = spotlight, hasLibraries = true)
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = { openedItems += it },
                    onOpenShow = {},
                    onPlay = { id, title -> plays += id to title }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_play))
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).performClick()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).performClick()
        assertEquals(listOf("item-9" to "Arrival"), plays)
        assertEquals(listOf("item-9"), openedItems)
    }

    @Test
    fun `loading error and empty states render localized actions`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(displayName = "Alex", state = TvHomeState.Loading),
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvHome_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries))
            .assertDoesNotExist()
        assertEquals(0, retries)
    }

    @Test
    fun `error state focuses retry and invokes retry`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Error(context.getString(R.string.tvErrors_offline))
                    ),
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_refreshFailed))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsDisplayed()
            .assertIsFocused()
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `home without libraries shows setup guidance with refresh`() {
        var refreshes = 0
        val content = TvHomeMapper(context, TvDiscoveryMapper(context)).map(HomeResponse())
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(content)
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_noHighlightsMessage))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .assertIsDisplayed()
            .assertIsFocused()
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `home with a populated library and empty rails directs viewers to Library`() {
        val cinema = MediaLibrary(id = "cinema", name = "Cinema", type = "movie", itemCount = 2)
        val content = TvHomeMapper(context, TvDiscoveryMapper(context)).map(
            HomeResponse(libraries = listOf(cinema))
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(content)
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvHome_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvBrowse_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyMessage))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .assertIsFocused()
    }

    @Test
    fun `home falls back to first card when the focused card disappears`() {
        fun row(key: String, id: String, title: String): TvHomeRowUi = TvHomeRowUi(
            key = key,
            title = key,
            cards = listOf(
                TvHomeCardUi(
                    id = id,
                    title = title,
                    kind = TvEntryKind.Item
                )
            )
        )
        var state by mutableStateOf(
            TvHomeUiState(
                displayName = "Alex",
                state = TvHomeState.Loaded(
                    TvHomeContentUi(
                        rows = listOf(
                            row("featured", "first", "First"),
                            row("continue", "second", "Second")
                        )
                    )
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = state,
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").assertIsFocused()
        composeRule.runOnIdle {
            state = state.copy(
                state = TvHomeState.Loaded(
                    TvHomeContentUi(rows = listOf(row("continue", "second", "Second")))
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second").assertIsDisplayed().assertIsFocused()
    }

    private fun previewSpotlightState(): TvHomeUiState = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "item-c1",
                    title = "The Long Crossing",
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = "Harbor Lights, Season 2, Episode 3",
                    progress = 0.42f,
                    remainingMinutes = 35,
                    playable = true,
                    posterPath = "/preview/poster-harbor.png",
                    hasArtwork = true
                ),
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = "Featured",
                        cards = listOf(
                            TvHomeCardUi(
                                id = "show-1",
                                title = "The Show",
                                kind = TvEntryKind.Show
                            )
                        )
                    )
                ),
                hasLibraries = true
            )
        )
    )
}
