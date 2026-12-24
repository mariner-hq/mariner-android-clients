package blue.mariner.mariner.tv.shell

import android.content.Context
import android.os.LocaleList
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.core.design.MarinerImageUnavailableReason
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.testing.ShellFixtureServer
import blue.mariner.mariner.core.testing.ShellSeriesFixtures
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.core.testing.TestAndroidKeyStore
import blue.mariner.mariner.tv.MainActivity
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.home.TV_HOME_REFRESH_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_SIGNED_IN_TEST_TAG
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end smoke coverage for the real TV MainActivity, production Hilt
 * graph and hiltViewModel lookups over a deterministic shared local server
 * fixture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w960dp-h540dp")
class ProductionTvShellSmokeTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val previousLocale = Locale.getDefault()
    private val previousLocaleList = LocaleList.getDefault()
    private val previousTheme = MarinerThemeRuntime.current
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = ShellFixtureServer().start()
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()

    @Before
    fun setUp() {
        TestAndroidKeyStore.install()
        clearStoredPreferences()
        isolateSharedImageLoader()
        MarinerThemeRuntime.reset()
        Locale.setDefault(Locale.US)
        LocaleList.setDefault(LocaleList(Locale.US))
    }

    @After
    fun tearDown() {
        val failures = mutableListOf<Throwable>()
        fun attempt(action: () -> Unit) {
            try {
                action()
            } catch (error: Throwable) {
                failures += error
            }
        }
        attempt { scenarios.toList().forEach { it.close() } }
        scenarios.clear()
        attempt { clearStoredPreferences() }
        attempt { server.close() }
        attempt { isolateSharedImageLoader() }
        attempt { TestAndroidKeyStore.uninstall() }
        attempt {
            MarinerThemeRuntime.reset()
            MarinerThemeRuntime.apply(previousTheme, cache = false)
        }
        attempt { Locale.setDefault(previousLocale) }
        attempt { LocaleList.setDefault(previousLocaleList) }
        attempt { verifyIsolationRestored() }
        if (failures.isNotEmpty()) {
            val first = failures.first()
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    @Test
    fun `sign in opens home detail back and survives activity recreation`() {
        val scenario = launch()
        awaitLogin()

        val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
        serverField.performTextInput(server.baseUrl())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(ShellWireFixtures.USERNAME)
        fields[1].performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsEnabled()
            .performClick()

        awaitSignedInText(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .assertIsDisplayed()
            .assertContentDescriptionEquals(context.getString(R.string.tvShell_signedInAs, "Alex"))
        composeRule.onNodeWithText("Alex", useUnmergedTree = true).assertIsDisplayed()

        val login = server.requestsTo("/api/v1/auth/login").single()
        assertEquals("POST", login.method)
        val home = server.requestsTo("/api/v1/home").single()
        assertEquals("Bearer ${ShellWireFixtures.SESSION_TOKEN}", home.header("Authorization"))
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, home.header("X-Mariner-Device"))

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        awaitSignedInText(context.getString(R.string.tvDetail_play))
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )

        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()

        scenario.recreate()
        composeRule.waitForIdle()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        assertEquals(1, server.requestsTo("/api/v1/auth/login").size)
        assertRequestContract()
    }

    @Test
    fun `persisted signed in session restores home without showing login`() {
        runBlocking {
            SessionStorageFactory.createSessionPersistence(context).write(
                Session(
                    serverUrl = server.baseUrl(),
                    sessionToken = ShellWireFixtures.SESSION_TOKEN,
                    deviceToken = ShellWireFixtures.DEVICE_TOKEN,
                    userId = "user-1",
                    username = ShellWireFixtures.USERNAME,
                    displayName = "Alex",
                    profileId = "profile-1",
                    profileKind = "standard"
                )
            )
            SessionStorageFactory.createServerAddressPreferences(context)
                .remember(server.baseUrl())
        }

        launch()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title))
            .assertDoesNotExist()
        assertTrue(server.requestsTo("/api/v1/auth/login").isEmpty())
        assertTrue(server.requestsTo("/api/v1/auth/me").isNotEmpty())
        val home = server.requestsTo("/api/v1/home")
        assertEquals(1, home.size)
        assertRequestContract()
    }

    @Test
    fun `rail remote journey retains destinations restores focus and survives recreation`() {
        val scenario = launchAndSignIn()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search))
            .assertDoesNotExist()

        val details = context.getString(R.string.tvHome_details)
        val firstAction = composeRule.onNodeWithText(details).assertIsFocused()
        firstAction.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused()

        composeRule.onNodeWithTag("tv-rail-Home")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Search")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        val query = composeRule.onAllNodes(hasSetTextAction())[0]
        query.assertIsFocused()
        query.performTextInput("Arr")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tv-rail-Library")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Library")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitSignedInText("Movies")
        composeRule.onNodeWithTag("tv-rail-Library").assertIsSelected()
        composeRule.onNodeWithText("Movies").assertIsFocused()

        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(details).assertIsFocused()

        composeRule.onNodeWithTag("tv-rail-Search")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Arr")

        scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Arr")
        composeRule.onNodeWithContentDescription(context.getString(R.string.tvCommon_back))
            .performClick()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(details).assertIsFocused()

        composeRule.onNodeWithTag("tv-rail-Account")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Account")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Account").assertIsSelected()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(details).assertIsFocused()

        val item = composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE)
        item.performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        item.assertIsFocused()
        item.performKeyInput { pressKey(Key.DirectionCenter) }
        awaitSignedInText(context.getString(R.string.tvDetail_play))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsFocused()

        scenario.recreate()
        composeRule.waitForIdle()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()

        val homeRequests = server.requestsTo("/api/v1/home").size
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            server.requestsTo("/api/v1/home").size > homeRequests
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        assertEquals(1, server.requestsTo("/api/v1/auth/login").size)
        assertRequestContract()
    }

    @Test
    fun `rail activation paths select destinations and ignore unpaired key up`() {
        launchAndSignIn()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()

        composeRule.onNodeWithTag("tv-rail-Library")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Library")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        awaitSignedInText("Movies")
        composeRule.onNodeWithTag("tv-rail-Library").assertIsSelected()
        composeRule.onNodeWithText("Movies").assertIsFocused()

        composeRule.onNodeWithTag("tv-rail-Account")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Account")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.NumPadEnter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Account").assertIsSelected()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()

        composeRule.onNodeWithTag("tv-rail-Home")
            .performSemanticsAction(SemanticsActions.OnClick)
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()

        composeRule.onNodeWithTag("tv-rail-Home")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home")
            .assertIsFocused()
            .performKeyInput {
                keyDown(Key.DirectionCenter)
                keyDown(Key.DirectionDown)
                keyUp(Key.DirectionCenter)
                keyUp(Key.DirectionDown)
            }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithTag("tv-rail-Search")
            .assertIsFocused()
            .assertIsNotSelected()
        assertRequestContract()
    }

    @Test
    fun `rail focus survives background home shelf updates while home stays selected`() {
        launchAndSignIn()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()

        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()

        server.publishHomeResponse(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON)
        val homeRequests = server.requestsTo("/api/v1/home").size
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            server.requestsTo("/api/v1/home").size > homeRequests
        }
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Updated Show") }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText("Updated Show").assertIsDisplayed()
        assertRequestContract()
    }

    @Test
    fun `rail reentry restores lower shelf identity across search back`() {
        server.publishHomeResponse(ShellWireFixtures.SHELVED_HOME_RESPONSE_JSON)
        val scenario = launchAndSignIn()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume)).assertIsFocused()
        composeRule.onNodeWithText(ShellWireFixtures.SILENT_ORBIT_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_resume))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sample Show").assertIsFocused()
        composeRule.onNodeWithText("Sample Show")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.LAST_LIGHTHOUSE_TITLE)
            .assertIsFocused()
            .assertIsDisplayed()

        composeRule.onNodeWithText(ShellWireFixtures.LAST_LIGHTHOUSE_TITLE)
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home")
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.LAST_LIGHTHOUSE_TITLE)
            .assertIsFocused()
            .assertIsDisplayed()

        composeRule.onNodeWithText(ShellWireFixtures.LAST_LIGHTHOUSE_TITLE)
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Search")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithTag("tv-rail-Home")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home")
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.LAST_LIGHTHOUSE_TITLE)
            .assertIsFocused()
            .assertIsDisplayed()
        assertRequestContract()
    }

    @Test
    fun `show season episode detail journey restores focus through hardware back`() {
        server.publishHomeResponse(
            """
            {
              "libraries": [],
              "featured": [{"kind": "tv", "show": ${ShellWireFixtures.SHOW_SUMMARY_JSON}, "episode_count": 1}],
              "continue_watching": [],
              "up_next": [],
              "favorites": [],
              "recently_added": []
            }
            """.trimIndent()
        )
        val scenario = launch()
        signIn()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.SHOW_TITLE)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.SHOW_TITLE) &&
                hasText(ShellSeriesFixtures.SEASON_TITLE)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellSeriesFixtures.SEASON_TITLE)
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.EPISODE_TITLE)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellSeriesFixtures.EPISODE_TITLE)
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_play)) &&
                hasText(ShellSeriesFixtures.EPISODE_TITLE)
        }
        composeRule.waitForIdle()
        assertEquals(
            1,
            server.requestsTo("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}").size
        )
        assertEquals(
            1,
            server.requestsTo("/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}").size
        )
        assertEquals(
            1,
            server.requestsTo(
                "/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}/items"
            ).size
        )
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellSeriesFixtures.EPISODE_ID}").size
        )

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.EPISODE_TITLE)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellSeriesFixtures.EPISODE_TITLE)
            .assertIsFocused()
            .assertIsDisplayed()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.SEASON_TITLE)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellSeriesFixtures.SEASON_TITLE)
            .assertIsFocused()
            .assertIsDisplayed()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.SHOW_TITLE) &&
                hasText(context.getString(R.string.tvHome_details))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()
        assertRequestContract()
    }

    @Test
    fun `episode detail back restores offscreen season episode identity and exact bounds`() {
        val showTitle = ShellSeriesFixtures.SHOW_TITLE
        val seasonTitle = "Season 1"
        val episodes = (1..8).map { index ->
            NestedEpisodeFixture("episode-$index", index, "Episode $index")
        }
        publishSeries(
            showTitle = showTitle,
            seasons = listOf(
                NestedSeasonFixture(
                    id = ShellSeriesFixtures.SEASON_ID,
                    number = 1,
                    title = seasonTitle,
                    year = 2020,
                    episodes = episodes
                )
            )
        )
        server.publishHomeResponse(featuredShowHomeResponse())
        val scenario = launch()
        signIn()
        awaitFeaturedShow()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitShowSeason(seasonTitle)
        composeRule.onNodeWithText(seasonTitle)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Episode 1") }
        composeRule.waitForIdle()
        repeat(4) { step ->
            composeRule.onNodeWithText("Episode ${step + 1}")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        val episodeBounds = composeRule.onNodeWithText("Episode 5")
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Episode 5")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_play)) && hasText("Episode 5")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-detail-play").assertIsFocused()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Episode 5") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 5").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        assertEquals(
            episodeBounds,
            composeRule.onNodeWithText("Episode 5").getUnclippedBoundsInRoot()
        )
        assertRequestContract()
    }

    @Test
    fun `season detail back restores offscreen show season identity and exact bounds`() {
        val showTitle = ShellSeriesFixtures.SHOW_TITLE
        val seasons = (1..8).map { index ->
            NestedSeasonFixture(
                id = "season-$index",
                number = index,
                title = "Season $index",
                year = 2020,
                episodes = listOf(NestedEpisodeFixture("episode-$index-1", 1, "Episode $index-1"))
            )
        }
        publishSeries(showTitle = showTitle, seasons = seasons)
        server.publishHomeResponse(featuredShowHomeResponse())
        val scenario = launch()
        signIn()
        awaitFeaturedShow()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitShowSeason("Season 1")
        repeat(5) { step ->
            composeRule.onNodeWithText("Season ${step + 1}")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        val seasonBounds = composeRule.onNodeWithText("Season 6")
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Season 6")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Episode 6-1") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 6-1").assertIsFocused()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText("Season 6") && !hasText("Episode 6-1")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 6").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        assertEquals(
            seasonBounds,
            composeRule.onNodeWithText("Season 6").getUnclippedBoundsInRoot()
        )
        assertRequestContract()
    }

    @Test
    fun `missing art show and season back restore nested focus before further keys`() {
        val showTitle = "No Artwork Series"
        val season = NestedSeasonFixture(
            id = "season-specials",
            number = 0,
            title = "Specials",
            year = 2020,
            episodes = listOf(NestedEpisodeFixture("episode-special-1", 1, "Special One"))
        )
        publishSeries(showTitle = showTitle, seasons = listOf(season))
        val summary = ShellWireFixtures.SHOW_SUMMARY_JSON.replace(
            "\"title\": \"Sample Show\"",
            "\"title\": \"$showTitle\""
        )
        server.publishHomeResponse(featuredShowHomeResponse(summary))
        val scenario = launch()
        signIn()
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText(showTitle) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_seasons)) && hasText("Specials")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Specials")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Special One") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Special One")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_play)) && hasText("Special One")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-detail-play").assertIsFocused()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Special One") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Special One").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_seasons)) && hasText("Specials")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Specials").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        assertTrue(
            "Missing-art detail journey must not request artwork: ${server.requestTargets()}",
            server.requestTargets().none { it.contains("/images/") }
        )
        assertRequestContract()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 1.5f)
    fun `rtl 150 percent nested detail back restores season and episode focus before keys`() {
        val showTitle = ShellSeriesFixtures.SHOW_TITLE
        val seasons = (1..4).map { index ->
            NestedSeasonFixture(
                id = "season-$index",
                number = index,
                title = "Season $index",
                year = 2020,
                episodes = (1..3).map { episode ->
                    NestedEpisodeFixture(
                        "episode-$index-$episode",
                        episode,
                        "Episode $index-$episode"
                    )
                }
            )
        }
        publishSeries(showTitle = showTitle, seasons = seasons)
        server.publishHomeResponse(featuredShowHomeResponse())
        val scenario = launch()
        signIn()
        awaitFeaturedShow()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitShowSeason("Season 1")
        repeat(2) { step ->
            composeRule.onNodeWithText("Season ${step + 1}")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        val seasonBounds = composeRule.onNodeWithText("Season 3")
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Season 3")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Episode 3-1") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 3-1")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        val episodeBounds = composeRule.onNodeWithText("Episode 3-2")
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Episode 3-2")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_play)) && hasText("Episode 3-2")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-detail-play").assertIsFocused()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Episode 3-2") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 3-2").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        assertEquals(
            episodeBounds,
            composeRule.onNodeWithText("Episode 3-2").getUnclippedBoundsInRoot()
        )

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_seasons)) && hasText("Season 3")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 3").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        assertEquals(
            seasonBounds,
            composeRule.onNodeWithText("Season 3").getUnclippedBoundsInRoot()
        )
        assertRequestContract()
    }

    @Test
    fun `hero details opens item detail and back restores hero focus`() {
        server.publishHomeResponse(
            """
            {
              "libraries": [],
              "featured": [{"kind": "movie", "item": ${ShellWireFixtures.ITEM_SUMMARY_JSON}}],
              "continue_watching": [],
              "up_next": [],
              "favorites": [],
              "recently_added": []
            }
            """.trimIndent()
        )
        val scenario = launchAndSignIn()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        val details = context.getString(R.string.tvHome_details)
        composeRule.onNodeWithText(details)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(details)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitSignedInText(context.getString(R.string.tvDetail_play))
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()

        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(details).assertIsFocused()
        assertRequestContract()
    }

    @Test
    fun `rail focus survives late home load while home stays selected`() {
        server.holdNextHomeResponse()
        launchAndAwaitShell()
        assertTrue(
            "Expected the home request to wait on the fixture gate",
            server.awaitHeldHomeRequest(10_000)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected().assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()

        server.publishHomeResponse(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON)
        composeRule.waitUntil(timeoutMillis = 10_000) { hasText("Updated Show") }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText("Updated Show").assertIsDisplayed()
        assertRequestContract()
    }

    @Test
    fun `resumed hero details back from actual keys restores details focus`() {
        server.publishHomeResponse(
            ShellWireFixtures.SHELVED_HOME_RESPONSE_JSON.replace(
                "\"${ShellWireFixtures.SILENT_ORBIT_ID}\"",
                "\"${ShellWireFixtures.ITEM_ID}\""
            )
        )
        val scenario = launch()
        signIn()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvHome_resume))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-home-play").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-play")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvHome_resume))
        }
        composeRule.onNodeWithTag("tv-home-play").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-play")
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-home-details").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-details")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvDetail_play))
        }
        composeRule.waitForIdle()
        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvHome_resume))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-home-details").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
    }

    @Test
    fun `delayed refresh keeps focus ignores repeats and reports success and failure`() {
        server.publishHomeResponse(ShellWireFixtures.SHELVED_HOME_RESPONSE_JSON)
        launchAndAwaitSpotlight()
        val loadingText = context.getString(R.string.tvCommon_loadingAccessibility)
        composeRule.onNodeWithTag("tv-home-play").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-play")
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        val refresh = composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
        refresh.assertIsFocused()
        val steadyBounds = refresh.getUnclippedBoundsInRoot()
        val initialHomeRequests = server.requestsTo("/api/v1/home").size

        server.holdNextHomeResponse()
        refresh.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertTrue("Expected refresh request to be held", server.awaitHeldHomeRequest(10_000))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        assertEquals(
            loadingText,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription]
        )
        assertTrue(hasText(loadingText))
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(initialHomeRequests + 1, server.requestsTo("/api/v1/home").size)

        server.publishHomeResponse(ShellWireFixtures.SHELVED_HOME_RESPONSE_JSON)
        composeRule.waitUntil(timeoutMillis = 10_000) { !hasText(loadingText) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()

        server.holdNextHomeResponse()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertTrue(
            "Expected failure refresh request to be held",
            server.awaitHeldHomeRequest(10_000)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertTrue(hasText(loadingText))
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(initialHomeRequests + 2, server.requestsTo("/api/v1/home").size)

        server.publishHomeResponse("not-json")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvHome_refreshFailed))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        assertEquals(initialHomeRequests + 2, server.requestsTo("/api/v1/home").size)
    }

    private data class NestedSeasonFixture(
        val id: String,
        val number: Int,
        val title: String,
        val year: Int?,
        val episodes: List<NestedEpisodeFixture> = emptyList()
    )

    private data class NestedEpisodeFixture(
        val id: String,
        val number: Int,
        val title: String,
        val missing: Boolean = false
    )

    private fun featuredShowHomeResponse(
        showSummaryJson: String = ShellWireFixtures.SHOW_SUMMARY_JSON
    ): String = """
        {
          "libraries": [],
          "featured": [{"kind": "tv", "show": $showSummaryJson, "episode_count": 1}],
          "continue_watching": [],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
    """.trimIndent()

    private fun publishSeries(showTitle: String, seasons: List<NestedSeasonFixture>) {
        server.publishShowDetailResponse(
            ShellSeriesFixtures.SHOW_ID,
            nestedShowDetailJson(showTitle, seasons)
        )
        seasons.forEach { season ->
            server.publishSeasonDetailResponse(
                season.id,
                nestedSeasonDetailJson(showTitle, season)
            )
            server.publishSeasonItemsResponse(
                season.id,
                nestedSeasonItemsJson(showTitle, season)
            )
            season.episodes.forEach { episode ->
                server.publishItemDetailResponse(
                    episode.id,
                    nestedEpisodeDetailJson(episode, season.id)
                )
            }
        }
    }

    private fun nestedShowDetailJson(
        showTitle: String,
        seasons: List<NestedSeasonFixture>
    ): String {
        val seasonsJson = seasons.joinToString(",") { season ->
            val year = season.year?.toString() ?: "null"
            """
            {
              "id": "${season.id}",
              "show_id": "${ShellSeriesFixtures.SHOW_ID}",
              "season_number": ${season.number},
              "name": "${season.title}",
              "overview": "${season.title} overview.",
              "year": $year,
              "air_date": 1704067200,
              "poster_url": null,
              "backdrop_url": null,
              "needs_review": false
            }
            """.trimIndent()
        }
        return """
            {
              "show": {
                "id": "${ShellSeriesFixtures.SHOW_ID}",
                "library_id": "library-1",
                "title": "$showTitle",
                "overview": "A sample show.",
                "year": 2020,
                "poster_url": null,
                "backdrop_url": null,
                "needs_review": false,
                "content_rating": "TV-14",
                "status": "Returning Series",
                "original_language": "en",
                "original_country": "US",
                "original_network": "Mariner Network",
                "score": 8.4,
                "mariner_score": 80.0,
                "mariner_popularity": 88.5,
                "first_aired": 1704067200,
                "last_aired": 1735689600,
                "next_aired": 1767225600,
                "average_runtime": 45
              },
              "seasons": [$seasonsJson],
              "cast": [],
              "crew": [],
              "trailers": [],
              "companies": [],
              "genres": [{"id": "genre-1", "key": "science_fiction", "name": "Science fiction"}]
            }
        """.trimIndent()
    }

    private fun nestedSeasonDetailJson(showTitle: String, season: NestedSeasonFixture): String {
        val year = season.year?.toString() ?: "null"
        return """
            {
              "season": {
                "id": "${season.id}",
                "show_id": "${ShellSeriesFixtures.SHOW_ID}",
                "season_number": ${season.number},
                "name": "${season.title}",
                "overview": "${season.title} overview.",
                "year": $year,
                "air_date": 1704067200,
                "poster_url": null,
                "backdrop_url": null,
                "needs_review": false
              },
              "show": {
                "id": "${ShellSeriesFixtures.SHOW_ID}",
                "title": "$showTitle"
              },
              "cast": [],
              "crew": [],
              "trailers": [],
              "genres": [{"id": "genre-1", "key": "science_fiction", "name": "Science fiction"}]
            }
        """.trimIndent()
    }

    private fun nestedSeasonItemsJson(showTitle: String, season: NestedSeasonFixture): String {
        val items = season.episodes.joinToString(",") { episode ->
            val missingSince = if (episode.missing) "1704067200" else "null"
            """
            {
              "id": "${episode.id}",
              "title": "${episode.title}",
              "year": 2020,
              "overview": "An episode from the harbor.",
              "poster_url": null,
              "backdrop_url": null,
              "position_seconds": null,
              "duration_seconds": 2700.0,
              "episode_number": ${episode.number},
              "season_number": ${season.number},
              "show_title": "$showTitle",
              "favorited": false,
              "album_id": null,
              "missing_since": $missingSince
            }
            """.trimIndent()
        }
        return """
            {
              "items": [$items],
              "total": ${season.episodes.size},
              "offset": 0,
              "limit": 24,
              "next_cursor": null
            }
        """.trimIndent()
    }

    private fun nestedEpisodeDetailJson(episode: NestedEpisodeFixture, seasonId: String): String =
        ShellSeriesFixtures.EPISODE_DETAIL_JSON
            .replace(
                "\"id\": \"${ShellSeriesFixtures.EPISODE_ID}\"",
                "\"id\": \"${episode.id}\""
            )
            .replace(
                "\"title\": \"${ShellSeriesFixtures.EPISODE_TITLE}\"",
                "\"title\": \"${episode.title}\""
            )
            .replace(
                "\"season_id\": \"${ShellSeriesFixtures.SEASON_ID}\"",
                "\"season_id\": \"$seasonId\""
            )
            .replace("\"episode_number\": 1", "\"episode_number\": ${episode.number}")

    private fun awaitFeaturedShow() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.SHOW_TITLE)
        }
        composeRule.waitForIdle()
    }

    private fun awaitShowSeason(seasonTitle: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(ShellSeriesFixtures.SHOW_TITLE) && hasText(seasonTitle)
        }
        composeRule.waitForIdle()
    }

    private fun launchAndAwaitSpotlight(): ActivityScenario<MainActivity> {
        val scenario = launch()
        signIn()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvHome_resume))
        }
        composeRule.waitForIdle()
        return scenario
    }

    private fun launchAndSignIn(): ActivityScenario<MainActivity> {
        val scenario = launch()
        signIn()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        return scenario
    }

    private fun launchAndAwaitShell(): ActivityScenario<MainActivity> {
        val scenario = launch()
        signIn()
        val identity = context.getString(R.string.tvShell_signedInAs, "Alex")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithContentDescription(identity)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        return scenario
    }

    private fun signIn() {
        awaitLogin()
        val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
        serverField.performTextInput(server.baseUrl())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(ShellWireFixtures.USERNAME)
        fields[1].performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsEnabled()
            .performClick()
    }

    private fun clearStoredPreferences() {
        runBlocking {
            SessionStorageFactory.createSessionPersistence(context).clear()
            SessionStorageFactory.createServerAddressPreferences(context).clear()
            SessionStorageFactory.createThemeCachePreferences(context).clear()
        }
    }

    private fun isolateSharedImageLoader() {
        MarinerImageLoader.Shared.configure(namespace = null, fetcher = null)
        MarinerImageLoader.Shared.clear()
    }

    private fun verifyIsolationRestored() {
        assertEquals("Locale default leaked across tests", previousLocale, Locale.getDefault())
        assertEquals(
            "LocaleList default leaked across tests",
            previousLocaleList.toString(),
            LocaleList.getDefault().toString()
        )
        assertEquals(
            "Theme runtime leaked across tests",
            previousTheme,
            MarinerThemeRuntime.current
        )
        assertNull(
            "Shared image loader namespace leaked across tests",
            MarinerImageLoader.Shared.namespace
        )
        val imageResult = runBlocking {
            MarinerImageLoader.Shared.load("/teardown-isolation.webp")
        }
        assertEquals(
            "Shared image loader fetcher leaked across tests",
            MarinerImageUnavailableReason.NoFetcher,
            (imageResult as? MarinerImageResult.Unavailable)?.reason
        )
    }

    private fun assertRequestContract() {
        assertTrue(
            "Unexpected requests: ${server.unexpectedRequests}",
            server.unexpectedRequests.isEmpty()
        )
        assertTrue(
            "Protected requests missing auth: ${server.missingAuthRequests.map { it.path }}",
            server.missingAuthRequests.isEmpty()
        )
        val protected = server.protectedRequests()
        assertTrue("Expected protected requests", protected.isNotEmpty())
        protected.forEach { request ->
            assertEquals(
                "Authorization for ${request.method} ${request.path}",
                "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
                request.header("Authorization")
            )
            assertEquals(
                "Device header for ${request.method} ${request.path}",
                ShellWireFixtures.DEVICE_TOKEN,
                request.header("X-Mariner-Device")
            )
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also { scenarios += it }

    private fun awaitLogin() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(context.getString(R.string.tvLogin_title))
        }
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertIsDisplayed()
    }

    private fun awaitSignedInText(text: String, allowTransientLogin: Boolean = false) {
        val loginTitle = context.getString(R.string.tvLogin_title)
        val connectText = context.getString(R.string.tvLogin_connect)
        val continueText = context.getString(R.string.tvLogin_continue)
        val sessionNotices = listOf(
            R.string.tvLogin_sessionExpired,
            R.string.tvLogin_sessionNotSaved,
            R.string.tvLogin_sessionRestoreFailed,
            R.string.tvLogin_signOutClearFailed
        ).map(context::getString)
        var failure: AssertionError? = null
        try {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                if (hasText(text)) return@waitUntil true
                val notice = sessionNotices.firstOrNull(::hasText)
                if (notice != null) {
                    failure = AssertionError(
                        "Unexpected session notice on login screen while waiting for '$text': " +
                            "'$notice'; requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                val loginVisible = hasText(loginTitle)
                val loginReady = hasText(connectText) || hasText(continueText)
                val bounced = loginVisible && (loginReady || !allowTransientLogin)
                if (bounced) {
                    failure = AssertionError(
                        "Unexpected login bounce while waiting for '$text'; " +
                            "requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                false
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for '$text'; requests=${server.requestTargets()}; " +
                    "unexpected=${server.unexpectedRequests}",
                error
            )
        }
        failure?.let { throw it }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun hasText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
}
