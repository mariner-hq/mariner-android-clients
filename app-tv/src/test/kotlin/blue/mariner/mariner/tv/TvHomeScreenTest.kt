package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvHomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun loadedState(): TvHomeUiState {
        val mapper = TvHomeMapper(context, TvDiscoveryMapper(context))
        return TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(mapper.map(sampleTvHome()))
        )
    }

    @Test
    fun `loaded home shows signed in name rows cards and opens destinations`() {
        val openedItems = mutableListOf<String>()
        val openedShows = mutableListOf<String>()
        var browse = 0
        var search = 0
        var account = 0
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = loadedState(),
                    onRetry = {},
                    onRefresh = {},
                    onOpenBrowse = { browse += 1 },
                    onOpenSearch = { search += 1 },
                    onOpenAccount = { account += 1 },
                    onOpenItem = { openedItems += it },
                    onOpenShow = { openedShows += it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvShell_signedInAs, "Alex"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_featured))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_continueWatching))
            .assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Continue Movie").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onNodeWithText("30% watched").assertIsDisplayed()

        composeRule.onNodeWithText("The Show").performClick()
        assertEquals(listOf("show-1"), openedShows)
        composeRule.onNodeWithText("Continue Movie").performClick()
        assertEquals(listOf("item-c1"), openedItems)

        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_account)).performClick()
        assertEquals(1, browse)
        assertEquals(1, search)
        assertEquals(1, account)
    }

    @Test
    fun `dpad moves focus to next row and center activates focused card`() {
        val openedShows = mutableListOf<String>()
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = loadedState(),
                    onRetry = {},
                    onRefresh = {},
                    onOpenBrowse = {},
                    onOpenSearch = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onOpenShow = { openedShows += it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Show").assertIsFocused()
        composeRule.onNodeWithText("The Show").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals(listOf("show-1"), openedShows)
        composeRule.onNodeWithText("The Show").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue Movie").assertIsFocused()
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
                    onOpenBrowse = {},
                    onOpenSearch = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvHome_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries))
            .assertIsFocused()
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
                    onOpenBrowse = {},
                    onOpenSearch = {},
                    onOpenAccount = {},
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
    fun `empty home renders honest empty state with refresh`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(TvHomeContentUi())
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenBrowse = {},
                    onOpenSearch = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .assertIsDisplayed()
            .assertIsFocused()
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `empty home with libraries shows a distinct no items message`() {
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(TvHomeContentUi(hasLibraries = true))
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenBrowse = {},
                    onOpenSearch = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvHome_emptyNoItems))
            .assertIsDisplayed()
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
                    kind = blue.mariner.mariner.tv.discovery.TvEntryKind.Item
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
                    onOpenBrowse = {},
                    onOpenSearch = {},
                    onOpenAccount = {},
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
}
