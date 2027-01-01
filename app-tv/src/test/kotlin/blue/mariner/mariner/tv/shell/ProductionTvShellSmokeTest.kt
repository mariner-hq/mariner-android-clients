package blue.mariner.mariner.tv.shell

import android.content.Context
import android.os.LocaleList
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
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
import androidx.compose.ui.test.hasText as matchesText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.lifecycle.ViewModelProvider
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
import blue.mariner.mariner.tv.login.TvLoginViewModel
import blue.mariner.mariner.tv.navigation.TvNavigationViewModel
import blue.mariner.mariner.tv.pressFocused
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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
        scenarios.forEach { scenario -> attempt { scenario.close() } }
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
        val scenario = launchAndAwaitHome()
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
    fun `credit opens scoped filmography and Back restores the exact title and crew member`() {
        checkCreditReturn(crew = true)
    }

    @Test
    @Config(qualifiers = "en-w1920dp-h1080dp")
    fun `Back through repeated movie restores second cast position and horizontal navigation`() {
        checkCreditReturn(crew = false, longOverview = true)
    }

    @Test
    @Config(qualifiers = "en-w1280dp-h720dp")
    fun `Back restores cast below a short synopsis without shifting the heading`() {
        checkCreditReturn(crew = false)
    }

    private fun checkCreditReturn(crew: Boolean, longOverview: Boolean = false) {
        val detail = JSONObject(ShellWireFixtures.ITEM_DETAIL_JSON)
        if (longOverview) {
            detail.put("overview", "A long synopsis pushes cast below the fold. ".repeat(45))
        }
        val cast = JSONArray("""[{"id":"c","person_id":"cast","name":"Lee"}]""")
        cast.put(JSONObject("""{"id":"d","person_id":"director","name":"Robin"}"""))
        cast.put(
            JSONObject("""{"id":"e","person_id":"director","name":"Robin"}""")
                .put("character_name", "Pilot")
        )
        repeat(24) {
            cast.put(JSONObject("""{"id":"c$it","person_id":"p$it","name":"Actor $it"}"""))
        }
        detail.put("cast", cast)
        detail.put(
            "crew",
            JSONArray("""[{"id":"j","person_id":"director","name":"River","job":"Director"}]""")
        )
        server.publishItemDetailResponse(ShellWireFixtures.ITEM_ID, detail.toString())
        server.publishPersonResponses(
            "director",
            """{"id":"director","name":"River","credit_count":2}""",
            """
            {"items":[
              {"kind":"tv","show":${ShellWireFixtures.SHOW_SUMMARY_JSON}},
              {"kind":"movie","item":${ShellWireFixtures.ITEM_SUMMARY_JSON}}
            ],"total":2}
            """.trimIndent()
        )
        val scenario = focusMovieDetails(Key.DirectionRight)
        openFocused(context.getString(R.string.tvHome_details))
        val play = context.getString(R.string.tvDetail_play)
        awaitTitles(play)
        composeRule.onNodeWithText(play).assertIsFocused()
        val name = if (crew) "River" else "Robin"
        val target = composeRule.onAllNodes(matchesText(if (crew) name else "Lee") and isFocused())
        for (step in 1..25) {
            if (target.fetchSemanticsNodes().isNotEmpty()) break
            composeRule.pressFocused(Key.DirectionDown)
        }
        if (!crew) composeRule.pressFocused(Key.DirectionRight)
        val credit = composeRule.onNodeWithText(name)
        val bounds = credit.assertIsFocused().getUnclippedBoundsInRoot()
        openFocused(name)
        awaitTitles(ShellWireFixtures.ITEM_TITLE)
        composeRule.pressFocused(Key.DirectionRight)
        openFocused(ShellWireFixtures.ITEM_TITLE)
        awaitTitles(play)
        composeRule.onNodeWithText(play).assertIsFocused()
        scenario.hardwareBack()
        awaitTitles(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsFocused()
        scenario.backToRow(name, bounds)
        if (!crew) {
            composeRule.pressFocused(Key.DirectionLeft)
            composeRule.onNodeWithText("Lee").assertIsFocused()
        }
        assertEquals(1, server.requestsTo("/api/v1/people/director").size)
        assertEquals(1, server.requestsTo("/api/v1/people/director/credits").size)
        assertRequestContract()
    }

    @Test
    fun `search Down reaches people and stays in content at the last shelf`() {
        launchAndAwaitHome()
        focusSearchFromHero()
        val query = activateFocusedSearch()
        query.performTextInput("arrival")
        composeRule.waitForIdle()
        query.performImeAction()
        awaitTitles("Harbor Result 1", ShellWireFixtures.SEARCH_PERSON_NAME)
        val first = composeRule.onNodeWithText("Harbor Result 1")
        val person = composeRule.onNodeWithText(ShellWireFixtures.SEARCH_PERSON_NAME)
        first.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        person.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        person.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        first.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused().assertIsSelected()
    }

    @Test
    fun `rail remote journey retains destinations restores focus and survives recreation`() {
        val scenario = launchAndAwaitHome()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search))
            .assertDoesNotExist()

        focusSearchFromHero()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search)).assertIsDisplayed()
        val query = activateFocusedSearch()
        query.performTextInput("Arr")
        composeRule.waitForIdle()

        activateRail("Library")
        awaitSignedInText("Movies")
        composeRule.onNodeWithTag("tv-rail-Library").assertIsSelected()
        composeRule.onNodeWithText("Movies").assertIsFocused()

        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitHomeDetails()

        activateRail("Search")
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Arr")

        scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Arr")
        composeRule.onNodeWithContentDescription(context.getString(R.string.tvCommon_back))
            .performClick()
        awaitHomeDetails()

        activateRail("Account")
        composeRule.onNodeWithTag("tv-rail-Account").assertIsSelected()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitHomeDetails()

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
        launchAndAwaitHome()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        focusSearchFromHero()
        activateFocusedSearch()

        activateRail("Library", Key.Enter)
        awaitSignedInText("Movies")
        composeRule.onNodeWithTag("tv-rail-Library").assertIsSelected()
        composeRule.onNodeWithText("Movies").assertIsFocused()

        activateRail("Account", Key.NumPadEnter)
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
        launchAndAwaitHome()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        focusSearchFromHero()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()

        server.publishHomeResponse(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON)
        val homeRequests = server.requestsTo("/api/v1/home").size
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            server.requestsTo("/api/v1/home").size > homeRequests
        }
        assertUpdatedHomeKeepsRailFocus()
        assertRequestContract()
    }

    @Test
    fun `rail reentry restores lower shelf identity across search back`() {
        checkSearchBack(parkOnRail = true)
    }

    @Test
    fun `Back from second search result restores the lower Home shelf directly`() {
        checkSearchBack(parkOnRail = false)
    }

    private fun checkSearchBack(parkOnRail: Boolean) {
        server.publishHomeResponse(ShellWireFixtures.SHELVED_HOME_RESPONSE_JSON)
        val scenario = launchAndAwaitHome()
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
        val query = activateFocusedSearch()
        query.performTextInput("arrival")
        composeRule.waitForIdle()
        query.performImeAction()
        awaitTitles("Harbor Result 1", "Harbor Result 2")
        composeRule.onNodeWithText("Harbor Result 1").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Harbor Result 2").assertIsFocused()
        if (parkOnRail) {
            composeRule.onNodeWithText("Harbor Result 2")
                .performKeyInput { pressKey(Key.DirectionLeft) }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Harbor Result 1").assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionLeft) }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionUp) }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused().assertIsNotSelected()
        }
        scenario.hardwareBack()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        if (parkOnRail) {
            composeRule.onNodeWithTag("tv-rail-Home").assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionRight) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText(ShellWireFixtures.LAST_LIGHTHOUSE_TITLE)
            .assertIsFocused()
            .assertIsDisplayed()
        assertRequestContract()
    }

    @Test
    fun `show season episode detail journey restores focus through hardware back`() {
        val scenario = openShow()
        openFocused(ShellSeriesFixtures.SEASON_TITLE)
        awaitTitles(ShellSeriesFixtures.EPISODE_TITLE)
        openEpisode(ShellSeriesFixtures.EPISODE_TITLE)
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

        scenario.backToRow(ShellSeriesFixtures.EPISODE_TITLE)
        scenario.backToRow(ShellSeriesFixtures.SEASON_TITLE)
        scenario.hardwareBack()
        awaitTitles(ShellSeriesFixtures.SHOW_TITLE, context.getString(R.string.tvHome_details))
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()
        assertRequestContract()
    }

    @Test
    fun `episode detail back restores offscreen season episode identity and exact bounds`() {
        val episodes = (1..8).map { ShellEpisode("episode-$it", it, "Episode $it") }
        val scenario = openShow(listOf(ShellSeason(1, episodes)))
        openFocused("Season 1")
        awaitTitles("Episode 1")
        val bounds = moveDownTo(episodes.take(5).map { it.title })
        openEpisode("Episode 5")
        scenario.backToRow("Episode 5", bounds)
        assertRequestContract()
    }

    @Test
    fun `same frame show reopen resets season focus but keeps Search and deliberate rail focus`() {
        val seasons = shellSeasons(count = 8, episodesPerSeason = 1)
        val scenario = openShow(seasons)
        moveDownTo(seasons.take(6).map { it.title })
        activateRail("Search")
        val query = composeRule.onAllNodes(hasSetTextAction())[0]
        query.performTextInput("Arr")
        composeRule.waitForIdle()
        query.assertTextContains("Arr")
        activateRail("Home")
        awaitTitles("Season 6")
        composeRule.onNodeWithText("Season 6").assertIsFocused()

        fun reopenShow() {
            scenario.onActivity { activity ->
                val navigation = ViewModelProvider(activity)[TvNavigationViewModel::class.java]
                val show = navigation.uiState.value.current
                assertTrue(navigation.back())
                navigation.navigate(show)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Season 6").assertDoesNotExist()
            awaitTitles("Season 1")
        }

        reopenShow()
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        val rail = composeRule.onNodeWithTag("tv-rail-Search")
        rail.performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        rail.assertIsFocused()
        reopenShow()
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        rail.performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        activateFocusedSearch().assertTextContains("Arr")
        assertEquals(3, server.requestsTo("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}").size)
    }

    @Test
    fun `season detail back restores offscreen show season identity and exact bounds`() {
        val seasons = shellSeasons(count = 8, episodesPerSeason = 1)
        val scenario = openShow(seasons)
        val bounds = moveDownTo(seasons.take(6).map { it.title })
        openFocused("Season 6")
        awaitTitles("Episode 6-1")
        composeRule.onNodeWithText("Episode 6-1").assertIsFocused()
        scenario.backToRow("Season 6", bounds, absent = "Episode 6-1")
        assertRequestContract()
    }

    @Test
    fun `missing art show and season back restore nested focus before further keys`() {
        val season = ShellSeason(
            id = "season-specials",
            number = 0,
            title = "Specials",
            episodes = listOf(ShellEpisode("episode-special-1", 1, "Special One"))
        )
        val scenario = openShow(listOf(season), title = "No Artwork Series")
        val heading = context.getString(R.string.tvDetail_seasons)
        awaitTitles(heading, "Specials")
        openFocused("Specials")
        awaitTitles("Special One")
        openEpisode("Special One")
        scenario.backToRow("Special One")
        scenario.backToRow("Specials", heading = heading)
        assertTrue(
            "Missing-art detail journey must not request artwork: ${server.requestTargets()}",
            server.requestTargets().none { it.contains("/images/") }
        )
        assertRequestContract()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 1.5f)
    fun `rtl 150 percent nested detail back restores season and episode focus before keys`() {
        val seasons = shellSeasons(count = 4, episodesPerSeason = 3)
        val scenario = openShow(seasons)
        val seasonBounds = moveDownTo(seasons.take(3).map { it.title })
        openFocused("Season 3")
        awaitTitles("Episode 3-1")
        val episodeBounds = moveDownTo(listOf("Episode 3-1", "Episode 3-2"))
        openEpisode("Episode 3-2")
        scenario.backToRow("Episode 3-2", episodeBounds)
        scenario.backToRow(
            "Season 3",
            seasonBounds,
            heading = context.getString(R.string.tvDetail_seasons)
        )
        assertRequestContract()
    }

    @Test
    fun `hero details opens item detail and back restores hero focus`() {
        server.featureMovie()
        val scenario = launchAndAwaitHome()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        val details = context.getString(R.string.tvHome_details)
        composeRule.onNodeWithText(details)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        openFocused(details)
        awaitSignedInText(context.getString(R.string.tvDetail_play))
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()

        scenario.hardwareBack()
        awaitHomeDetails()
        assertRequestContract()
    }

    @Test
    fun `hero details reclaims transient rail focus before Down and one Back returns to Details`() {
        checkMovieDetailHandoff(Key.DirectionRight)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 1.5f)
    fun `rtl hero details reclaims transient rail focus and restores Details on Back`() {
        checkMovieDetailHandoff(Key.DirectionLeft)
    }

    private fun checkMovieDetailHandoff(towardDetails: Key) {
        val detail = JSONObject(ShellWireFixtures.ITEM_DETAIL_JSON)
        detail.put("overview", "A long overview for remote reading. ".repeat(80))
        server.publishItemDetailResponse(ShellWireFixtures.ITEM_ID, detail.toString())
        val scenario = focusMovieDetails(towardDetails)
        val details = context.getString(R.string.tvHome_details)
        // Model TV focus falling back to the selected rail as the old content leaves.
        composeRule.mainClock.autoAdvance = false
        try {
            openFocused(details)
            composeRule.onNodeWithTag("tv-rail-Home")
                .performSemanticsAction(SemanticsActions.RequestFocus)
                .assertIsFocused()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        awaitSignedInText(context.getString(R.string.tvDetail_play))
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsNotFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        composeRule.onNodeWithContentDescription(context.getString(R.string.tvDetail_readingArea))
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()
        assertEquals(1, server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size)
        scenario.hardwareBack()
        awaitHomeDetails()
        assertRequestContract()
    }

    @Test
    fun `hero details keeps deliberate rail focus on Back after normal content entry`() {
        val scenario = focusMovieDetails(Key.DirectionRight)
        openFocused(context.getString(R.string.tvHome_details))
        val play = context.getString(R.string.tvDetail_play)
        awaitTitles(play)
        composeRule.onNodeWithText(play).assertIsFocused()
        val rail = composeRule.onNodeWithTag("tv-rail-Home")
        rail.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        scenario.hardwareBack()
        awaitTitles(context.getString(R.string.tvHome_details))
        rail.assertIsFocused()
    }

    private fun focusMovieDetails(towardDetails: Key): ActivityScenario<MainActivity> {
        server.featureMovie()
        val scenario = launchAndAwaitHome()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-home-play").assertIsFocused()
            .performKeyInput { pressKey(towardDetails) }
        composeRule.waitForIdle()
        return scenario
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
        assertUpdatedHomeKeepsRailFocus()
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
        val scenario = launchAndAwaitSpotlight()
        composeRule.onNodeWithTag("tv-home-play").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-play")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        scenario.hardwareBack()
        awaitTitles(context.getString(R.string.tvHome_resume))
        composeRule.onNodeWithTag("tv-home-play").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-play")
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-home-details").assertIsFocused()
        composeRule.onNodeWithTag("tv-home-details")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        awaitTitles(context.getString(R.string.tvDetail_play))
        scenario.hardwareBack()
        awaitTitles(context.getString(R.string.tvHome_resume))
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

        fun assertRefreshStable() {
            refresh.assertIsFocused()
            assertEquals(steadyBounds, refresh.getUnclippedBoundsInRoot())
            composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        }

        fun holdRefreshAndRepeat(expectedRequests: Int) {
            server.holdNextHomeResponse()
            refresh.performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitForIdle()
            assertTrue("Expected refresh request to be held", server.awaitHeldHomeRequest(10_000))
            composeRule.waitForIdle()
            assertRefreshStable()
            assertEquals(
                loadingText,
                refresh.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            )
            assertTrue(hasText(loadingText))
            refresh.performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitForIdle()
            assertEquals(expectedRequests, server.requestsTo("/api/v1/home").size)
        }

        holdRefreshAndRepeat(initialHomeRequests + 1)
        server.publishHomeResponse(ShellWireFixtures.SHELVED_HOME_RESPONSE_JSON)
        composeRule.waitUntil(timeoutMillis = 10_000) { !hasText(loadingText) }
        composeRule.waitForIdle()
        assertRefreshStable()

        holdRefreshAndRepeat(initialHomeRequests + 2)
        server.publishHomeResponse("not-json")
        awaitTitles(context.getString(R.string.tvHome_refreshFailed))
        assertRefreshStable()
        assertEquals(initialHomeRequests + 2, server.requestsTo("/api/v1/home").size)
    }

    @Test
    fun `same user sign in drops retained Search and deliberate rail focus across recreation`() {
        val scenario = launchAndAwaitHome()
        focusSearchFromHero()
        val originalQuery = activateFocusedSearch()
        originalQuery.performTextInput("Old query")
        composeRule.waitForIdle()
        originalQuery.assertTextContains("Old query")
        activateRail("Home")
        awaitHomeDetails()
        focusSearchFromHero()

        // Replace the login without going through a signed-out composition.
        val fresh = "Replacement feed"
        server.publishHomeResponse(
            ShellWireFixtures.HOME_RESPONSE_JSON.replace(ShellWireFixtures.ITEM_TITLE, fresh)
        )
        scenario.onActivity { activity ->
            val login = ViewModelProvider(activity)[TvLoginViewModel::class.java]
            login.onServerAddressChange(server.baseUrl())
            login.onUsernameChange(ShellWireFixtures.USERNAME)
            login.onPasswordChange(ShellWireFixtures.PASSWORD)
            login.submit()
        }
        awaitSignedInText(fresh)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertDoesNotExist()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()
        scenario.onActivity { activity ->
            val model = ViewModelProvider(activity)[TvNavigationViewModel::class.java]
            assertEquals(1L, model.uiState.value.sessionEpoch)
        }
        scenario.recreate()
        composeRule.waitForIdle()
        awaitSignedInText(fresh)
        focusSearchFromHero()
        val query = activateFocusedSearch().fetchSemanticsNode()
        assertEquals("", query.config[SemanticsProperties.EditableText].text)
        assertEquals(2, server.requestsTo("/api/v1/auth/login").size)
    }

    private fun focusSearchFromHero() {
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
    }

    private fun activateFocusedSearch(): SemanticsNodeInteraction {
        composeRule.onNodeWithTag("tv-rail-Search")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Search").assertIsSelected()
        return composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
    }

    private fun activateRail(destination: String, key: Key = Key.DirectionCenter) {
        val item = composeRule.onNodeWithTag("tv-rail-$destination")
        item.performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        item.assertIsFocused().performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun awaitHomeDetails() {
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.tvHome_details)).assertIsFocused()
    }

    private fun assertUpdatedHomeKeepsRailFocus() {
        awaitTitles("Updated Show")
        composeRule.onNodeWithTag("tv-rail-Search").assertIsFocused()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        composeRule.onNodeWithText("Updated Show").assertIsDisplayed()
    }

    private fun awaitTitles(vararg titles: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) { titles.all(::hasText) }
        composeRule.waitForIdle()
    }

    private fun ActivityScenario<MainActivity>.hardwareBack() {
        onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun openShow(
        seasons: List<ShellSeason> = emptyList(),
        title: String = ShellSeriesFixtures.SHOW_TITLE
    ): ActivityScenario<MainActivity> {
        server.featureShow(title, seasons)
        val scenario = launchAndSignIn()
        awaitTitles(title)
        openFocused(context.getString(R.string.tvHome_details))
        val firstSeason = seasons.firstOrNull()?.title ?: ShellSeriesFixtures.SEASON_TITLE
        awaitTitles(title, firstSeason)
        return scenario
    }

    private fun openFocused(title: String) {
        composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun moveDownTo(titles: List<String>): DpRect {
        titles.dropLast(1).forEach { title ->
            composeRule.onNodeWithText(title)
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        return composeRule.onNodeWithText(titles.last())
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
    }

    private fun openEpisode(title: String) {
        openFocused(title)
        awaitTitles(context.getString(R.string.tvDetail_play), title)
        composeRule.onNodeWithTag("tv-detail-play").assertIsFocused()
    }

    private fun ActivityScenario<MainActivity>.backToRow(
        title: String,
        bounds: DpRect? = null,
        heading: String? = null,
        absent: String? = null
    ) {
        hardwareBack()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            hasText(title) &&
                (heading == null || hasText(heading)) &&
                (absent == null || !hasText(absent))
        }
        composeRule.waitForIdle()
        val row = composeRule.onNodeWithText(title).assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag("tv-rail-Home").assertIsNotFocused()
        if (bounds != null) assertEquals(bounds, row.getUnclippedBoundsInRoot())
    }

    private fun launchAndAwaitSpotlight(): ActivityScenario<MainActivity> {
        val scenario = launchAndSignIn()
        awaitTitles(context.getString(R.string.tvHome_resume))
        return scenario
    }

    private fun launchAndAwaitHome(): ActivityScenario<MainActivity> {
        val scenario = launchAndSignIn()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        return scenario
    }

    private fun launchAndAwaitShell(): ActivityScenario<MainActivity> {
        val scenario = launchAndSignIn()
        val identity = context.getString(R.string.tvShell_signedInAs, "Alex")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithContentDescription(identity)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tv-rail-Home").assertIsSelected()
        return scenario
    }

    private fun launchAndSignIn(): ActivityScenario<MainActivity> {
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
        return scenario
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
