package blue.mariner.mariner.tv

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_DETAILS_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_REFRESH_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvNavigationFocusState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import blue.mariner.mariner.tv.navigation.railItemTag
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
class TvHomeSpotlightFocusTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        context.contentResolver.notifyChange(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            null
        )
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
        MarinerThemeRuntime.reset()
    }

    private fun card(id: String, title: String) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item
    )

    private fun spotlight(playable: Boolean = true) = TvHomeSpotlightUi(
        id = "item-c1",
        title = "Continue Movie",
        kind = if (playable) TvEntryKind.Item else TvEntryKind.Show,
        source = if (playable) {
            TvHomeSpotlightSource.ContinueWatching
        } else {
            TvHomeSpotlightSource.Featured
        },
        metadata = "S1 E2",
        progress = if (playable) 0.4f else null,
        remainingMinutes = if (playable) 12 else null,
        playable = playable
    )

    private fun loadedState(
        spotlight: TvHomeSpotlightUi = spotlight(),
        rows: List<TvHomeRowUi> = listOf(
            TvHomeRowUi(
                key = "featured",
                title = "Featured",
                cards = listOf(card("f1", "Featured 1"), card("f2", "Featured 2"))
            ),
            TvHomeRowUi(
                key = "continue",
                title = "Continue watching",
                cards = listOf(card("c1", "Continue Card"))
            )
        )
    ) = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            TvHomeContentUi(spotlight = spotlight, rows = rows, hasLibraries = true)
        )
    )

    private fun noHeroState(title: String = "Featured 1") = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = null,
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = "Featured",
                        cards = listOf(
                            card("f1", title),
                            card("f2", "Featured 2")
                        )
                    ),
                    TvHomeRowUi(
                        key = "continue",
                        title = "Continue watching",
                        cards = listOf(card("c1", "Continue Card"))
                    )
                ),
                hasLibraries = true
            )
        )
    )

    @Composable
    private fun Home(state: TvHomeUiState) {
        TvHomeScreen(
            state = state,
            onRetry = {},
            onRefresh = {},
            onOpenItem = {},
            onOpenShow = {}
        )
    }

    private fun press(text: String, key: Key) {
        composeRule.onNodeWithText(text).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private val remoteInputMode = object : InputModeManager {
        override val inputMode: InputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode): Boolean = true
    }

    @Composable
    private fun RemoteContent(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalInputModeManager provides remoteInputMode, content = content)
    }

    @Test
    fun `hero action identity restores after detail and playback back`() {
        var showHome by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                Column {
                    if (showHome) {
                        holder.SaveableStateProvider("home") {
                            Home(loadedState())
                        }
                    } else {
                        Text("Detail or playback")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionRight)
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Detail or playback").assertIsDisplayed()
        composeRule.runOnIdle { showHome = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsDisplayed()

        press(context.getString(R.string.tvHome_details), Key.DirectionLeft)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showHome = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
    }

    @Test
    fun `rail return restores hero and lower shelf identity`() {
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Home(loadedState())
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()

        press(context.getString(R.string.tvHome_resume), Key.DirectionDown)
        composeRule.onNodeWithText("Featured 1").assertIsFocused()
        press("Featured 1", Key.DirectionDown)
        composeRule.onNodeWithText("Continue Card").assertIsFocused()
        press("Continue Card", Key.DirectionLeft)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue Card").assertIsFocused().assertIsDisplayed()

        press("Continue Card", Key.DirectionUp)
        press("Featured 1", Key.DirectionUp)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionRight)
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1280dp-h720dp")
    fun `rtl rail return restores hero and lower shelf identity`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        Home(loadedState())
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionDown)
        composeRule.onNodeWithText("Featured 1").assertIsFocused()
        press("Featured 1", Key.DirectionDown)
        composeRule.onNodeWithText("Continue Card").assertIsFocused()
        press("Continue Card", Key.DirectionRight)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue Card").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `delayed home load never steals deliberate rail focus`() {
        var state by mutableStateOf(
            TvHomeUiState(displayName = "Alex", state = TvHomeState.Loading)
        )
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Home(state)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()

        composeRule.runOnIdle { state = loadedState() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsNotFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsDisplayed()
    }

    @Test
    fun `refresh focus survives background spotlight and notice updates`() {
        var state by mutableStateOf(loadedState())
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(
            TV_HOME_REFRESH_TEST_TAG
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loaded.copy(
                    content = loaded.content.copy(
                        spotlight = spotlight().copy(title = "Updated Hero")
                    ),
                    refreshError = "Refresh failed"
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsNotFocused()
    }

    @Test
    fun `removed hero primary falls back to details without losing focus`() {
        var state by mutableStateOf(loadedState())
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle {
            state = loadedState(spotlight = spotlight(playable = false))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
    }

    @Test
    fun `detail back with transient rail fallback restores exact hero details`() {
        val focusState = TvNavigationFocusState()
        var showHome by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {},
                    focusState = focusState
                ) {
                    if (showHome) {
                        holder.SaveableStateProvider("home") {
                            Home(loadedState())
                        }
                    } else {
                        Text("Detail route")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionRight)
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Detail route").assertIsDisplayed()
        composeRule.runOnIdle { focusState.expectContentFocusOnReturn() }
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.runOnIdle { showHome = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsDisplayed()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .assertIsNotFocused()
    }

    @Test
    fun `search back style fallback rail focus stays until right restores content`() {
        val focusState = TvNavigationFocusState()
        var showHome by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {},
                    focusState = focusState
                ) {
                    if (showHome) {
                        holder.SaveableStateProvider("home") {
                            Home(loadedState())
                        }
                    } else {
                        Text("Other tab")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        press(context.getString(R.string.tvHome_resume), Key.DirectionRight)
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.runOnIdle { showHome = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsNotFocused()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
    }

    @Test
    fun `delayed refresh keeps focus blocks repeats and exposes loading semantics`() {
        var state by mutableStateOf(loadedState())
        var refreshes = 0
        val loading = context.getString(R.string.tvCommon_loadingAccessibility)
        composeRule.setContent {
            MarinerTheme {
                RemoteContent {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvHomeScreen(
                            state = state,
                            onRetry = {},
                            onRefresh = {
                                refreshes += 1
                                val loaded = state.state as TvHomeState.Loaded
                                state = state.copy(
                                    state = loaded.copy(isRefreshing = true, refreshError = null)
                                )
                            },
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        val steadyBounds = composeRule.onNodeWithTag(
            TV_HOME_REFRESH_TEST_TAG
        ).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        assertTrue(portLightPixelCount(composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)) > 100)
        assertEquals(
            loading,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription]
        )
        assertEquals(
            LiveRegionMode.Polite,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).fetchSemanticsNode()
                .config[SemanticsProperties.LiveRegion]
        )
        val loadingNode = composeRule.onNodeWithText(loading, useUnmergedTree = true)
        loadingNode.assertIsDisplayed()
        assertEquals(
            LiveRegionMode.Polite,
            loadingNode.fetchSemanticsNode().config[SemanticsProperties.LiveRegion]
        )
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()

        repeat(2) {
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
                .performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitForIdle()
            assertEquals(1, refreshes)
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
            assertTrue(
                portLightPixelCount(composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)) > 100
            )
        }

        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loaded.copy(
                    isRefreshing = false,
                    content = loaded.content.copy(
                        spotlight = spotlight().copy(title = "Updated Hero")
                    )
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithText("Updated Hero").assertIsDisplayed()
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()

        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(2, refreshes)

        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = "Refresh failed")
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        assertTrue(portLightPixelCount(composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)) > 100)
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            ).fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `no hero refresh keeps focus ring geometry and announcements through repeated center`() {
        var state by mutableStateOf(noHeroState())
        var refreshes = 0
        val loading = context.getString(R.string.tvCommon_loadingAccessibility)
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    TvHomeScreen(
                        state = state,
                        onRetry = {},
                        onRefresh = {
                            refreshes += 1
                            val loaded = state.state as TvHomeState.Loaded
                            state = state.copy(
                                state = loaded.copy(isRefreshing = true, refreshError = null)
                            )
                        },
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Featured 1").assertIsFocused()
        composeRule.onNodeWithText("Featured 1")
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        val steadyBounds = composeRule.onNodeWithTag(
            TV_HOME_REFRESH_TEST_TAG
        ).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        repeat(2) {
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
                .performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitForIdle()
        }
        assertEquals(1, refreshes)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        assertTrue(portLightPixelCount(composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)) > 100)
        assertEquals(
            loading,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription]
        )
        val loadingNode = composeRule.onNodeWithText(loading, useUnmergedTree = true)
        loadingNode.assertIsDisplayed()
        assertEquals(
            LiveRegionMode.Polite,
            loadingNode.fetchSemanticsNode().config[SemanticsProperties.LiveRegion]
        )
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()

        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loaded.copy(
                    isRefreshing = false,
                    content = loaded.content.copy(
                        rows = loaded.content.rows.mapIndexed { index, row ->
                            if (index != 0) {
                                row
                            } else {
                                row.copy(
                                    cards = row.cards.map { card ->
                                        if (card.id == "f1") {
                                            card.copy(title = "Featured Updated")
                                        } else {
                                            card
                                        }
                                    }
                                )
                            }
                        }
                    )
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        assertTrue(portLightPixelCount(composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)) > 100)
        composeRule.onNodeWithText("Featured Updated").assertIsDisplayed()
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = "Refresh failed")
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        assertTrue(portLightPixelCount(composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)) > 100)
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            ).fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `deliberate focus clear outside loading is not stolen back`() {
        var focusManager: FocusManager? = null
        composeRule.setContent {
            MarinerTheme {
                focusManager = LocalFocusManager.current
                Home(loadedState())
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(
            TV_HOME_REFRESH_TEST_TAG
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle { focusManager?.clearFocus(force = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsNotFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsNotFocused()
    }

    @Test
    fun `disposed refresh header does not leak a focus restore on reattach`() {
        var state by mutableStateOf(loadedState())
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(
            TV_HOME_REFRESH_TEST_TAG
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(state = TvHomeState.Loading)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertDoesNotExist()

        composeRule.runOnIdle { state = loadedState() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsNotFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
    }

    @Test
    fun `user navigation during refresh is never stolen back`() {
        var state by mutableStateOf(loadedState())
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                RemoteContent {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvHomeScreen(
                            state = state,
                            onRetry = {},
                            onRefresh = {
                                refreshes += 1
                                val loaded = state.state as TvHomeState.Loaded
                                state = state.copy(
                                    state = loaded.copy(isRefreshing = true, refreshError = null)
                                )
                            },
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()

        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(state = loaded.copy(isRefreshing = false))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsNotFocused()

        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsNotFocused()
    }

    @Test
    fun `spotlight feed keeps offscreen shelves lazy and bounded`() {
        val rows = (1..8).map { index ->
            TvHomeRowUi(
                key = "shelf-$index",
                title = "Shelf $index",
                cards = (1..8).map { cardIndex ->
                    card("shelf-$index-$cardIndex", "Shelf $index Card $cardIndex")
                }
            )
        }
        composeRule.setContent {
            MarinerTheme {
                Home(loadedState(rows = rows))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsDisplayed()
        composeRule.onNodeWithText("Shelf 8 Card 1").assertDoesNotExist()
    }

    @Test
    fun `reduced motion keeps hero focus ring visible`() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        context.contentResolver.notifyChange(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            null
        )
        composeRule.setContent {
            MarinerTheme {
                Home(loadedState())
            }
        }
        composeRule.waitForIdle()
        val action = composeRule.onNodeWithText(context.getString(R.string.tvHome_resume))
        action.assertIsFocused()
        assertTrue(focusRingPixelCount(action) > 100)
    }
}
