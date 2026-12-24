package blue.mariner.mariner.shell

import android.content.Context
import android.os.LocaleList
import android.os.Looper
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import blue.mariner.mariner.MainActivity
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.core.design.MarinerImageUnavailableReason
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.offline.DownloadWorkRuntimeRegistry
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.testing.ShellFixtureServer
import blue.mariner.mariner.core.testing.ShellSeriesFixtures
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.core.testing.TestAndroidKeyStore
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.MarinerLocaleResources
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end smoke coverage for the real mobile MainActivity, production Hilt
 * graph and hiltViewModel lookups over a deterministic shared local server
 * fixture at a compact phone viewport.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
class ProductionShellSmokeTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val harness = ProductionShellTestHarness(composeRule)
    private val context get() = harness.context
    private val server get() = harness.server

    @Before
    fun setUp() = harness.setUp()

    @After
    fun tearDown() = harness.tearDown()

    @Test
    fun `sign in opens home detail back and survives activity recreation`() {
        val scenario = harness.launch()
        harness.awaitLogin()

        composeRule.onAllNodes(hasSetTextAction())[0]
            .performScrollTo()
            .performTextInput(server.baseUrl())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextInput(ShellWireFixtures.USERNAME)
        fields[1].performScrollTo().performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
        harness.assertPrimaryDestinationsVisible()
        harness.awaitEventStreamOpens(1)
        assertNotNull(
            "Expected the signed-in session to configure the shared artwork loader",
            MarinerImageLoader.Shared.namespace
        )
        assertNotNull(
            "Expected the production application to install a download work runtime",
            DownloadWorkRuntimeRegistry.current()
        )
        val eventStreamsBeforeRecreate = server.eventStreamOpenCount
        assertEquals(
            "Expected one authenticated viewer event stream before recreation",
            1,
            eventStreamsBeforeRecreate
        )
        assertEquals(1, server.requestsTo("/api/v1/events").size)

        val login = server.requestsTo("/api/v1/auth/login").single()
        assertEquals("POST", login.method)
        val home = server.requestsTo("/api/v1/home").single()
        assertEquals("Bearer ${ShellWireFixtures.SESSION_TOKEN}", home.header("Authorization"))
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, home.header("X-Mariner-Device"))

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        harness.scrollToText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        harness.scrollToText("A linguist meets visitors.")
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()

        scenario.recreate()
        composeRule.waitForIdle()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()
        harness.awaitEventStreamOpens(eventStreamsBeforeRecreate + 1)
        assertEquals(
            "Expected one new authenticated viewer event stream after recreation",
            eventStreamsBeforeRecreate + 1,
            server.eventStreamOpenCount
        )
        assertEquals(server.eventStreamOpenCount, server.requestsTo("/api/v1/events").size)
        assertEquals(1, server.requestsTo("/api/v1/auth/login").size)
        harness.assertRequestContract()
    }

    @Test
    fun `persisted signed in session restores home without showing login`() {
        harness.persistSignedInSession()

        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertDoesNotExist()
        harness.awaitEventStreamOpens(1)
        assertEquals(
            "Expected one authenticated viewer event stream after session restore",
            1,
            server.eventStreamOpenCount
        )
        assertEquals(1, server.requestsTo("/api/v1/events").size)
        assertTrue(server.requestsTo("/api/v1/auth/login").isEmpty())
        assertTrue(server.requestsTo("/api/v1/auth/me").isNotEmpty())
        val home = server.requestsTo("/api/v1/home")
        assertEquals(1, home.size)
        harness.assertRequestContract()
    }

    @Test
    fun `account sign out confirms this account offline copies and returns to login`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)

        harness.selectTab(PrimaryDestination.Account)
        harness.awaitSignedInText(context.getString(R.string.account_title))
        harness.awaitAccountSectionsLoaded()
        harness.scrollToText(context.getString(R.string.common_signOut))
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).performClick()

        val dialogTitle = context.getString(R.string.account_signOutTitle)
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(dialogTitle).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutMessage))
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.common_cancel)) and
                hasClickAction() and
                hasAnyAncestor(isDialog())
        ).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(dialogTitle).assertDoesNotExist()
        composeRule.onAllNodesWithText(context.getString(R.string.account_title))[0]
            .assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.common_signOut))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(context.getString(R.string.account_signOutConfirm))
            .performClick()
        harness.awaitLogin()
        harness.awaitServerRequest("/api/v1/auth/logout")
        assertNull(
            runBlocking { SessionStorageFactory.createSessionPersistence(context).read() }
        )
        val logout = server.requestsTo("/api/v1/auth/logout").single()
        assertEquals("POST", logout.method)
        assertEquals(
            "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
            logout.header("Authorization")
        )
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, logout.header("X-Mariner-Device"))
        assertTrue(
            "Protected requests missing auth: ${server.missingAuthRequests.map { it.path }}",
            server.missingAuthRequests.isEmpty()
        )
        assertTrue(
            "Sign out must not delete server downloads: ${server.unexpectedRequests}",
            server.unexpectedRequests.none { it.contains("DELETE", ignoreCase = true) }
        )
        harness.assertRequestContract()
    }

    @Test
    fun `primary destinations retain per tab stacks search query and single home load`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertPrimaryDestinationsVisible()

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)

        harness.selectTab(PrimaryDestination.Search)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("arrival")
        composeRule.waitForIdle()

        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
        harness.scrollToText(context.getString(R.string.favorites_title))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).performClick()
        harness.awaitSignedInText(context.getString(R.string.favorites_title))
        harness.pressBack(scenario)
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()

        harness.selectTab(PrimaryDestination.Home)
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Search)
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        harness.selectTab(PrimaryDestination.Downloads)
        harness.awaitSignedInText(context.getString(R.string.downloads_emptyTitle))
        harness.selectTab(PrimaryDestination.Library)
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()

        assertEquals(
            "Home should load once across destinations and tab switches",
            1,
            server.requestsTo("/api/v1/home").size
        )
        harness.assertRequestContract()
    }

    @Test
    fun `library hub routes to browse and all destinations with one home load`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        harness.awaitSignedInText(context.getString(R.string.browse_emptyTitle))
        assertEquals(1, server.requestsTo("/api/v1/browse").size)
        harness.pressBack(scenario)
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
        harness.awaitSignedInText("Movies")

        val destinations = listOf(
            R.string.favorites_title to R.string.favorites_emptyTitle,
            R.string.collections_title to R.string.collections_emptyTitle,
            R.string.genres_title to R.string.genres_emptyTitle,
            R.string.people_title to R.string.people_emptyTitle,
            R.string.party_title to R.string.party_emptyTitle
        )
        destinations.forEach { (labelRes, emptyRes) ->
            val label = context.getString(labelRes)
            composeRule.onNodeWithTag("library-hub").performScrollToNode(hasText(label))
            composeRule.onNodeWithText(label)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .performClick()
            harness.awaitSignedInText(context.getString(emptyRes))
            harness.pressBack(scenario)
            composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
            assertEquals(
                "Unexpected home reload after $label: ${server.requestTargets()}",
                1,
                server.requestsTo("/api/v1/home").size
            )
        }
        // Smart playlists resolve rule lookup names through existing endpoints.
        val smartPlaylists = context.getString(R.string.smartPlaylists_title)
        composeRule.onNodeWithTag("library-hub").performScrollToNode(hasText(smartPlaylists))
        composeRule.onNodeWithText(smartPlaylists)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        harness.awaitSignedInText(context.getString(R.string.smartPlaylists_emptyTitle))
        harness.pressBack(scenario)
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
        assertTrue(
            "Library hub must not eagerly fetch artwork: ${server.requestTargets()}",
            server.requestTargets().none { it.contains("/images/") }
        )
        harness.assertRequestContract()
    }

    @Test
    fun `browse opens detail and restores page and tab state without duplicate loads`() {
        harness.persistSignedInSession()
        server.publishBrowseResponse(ShellWireFixtures.POPULATED_LIBRARY_ENTRIES_JSON)
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .performClick()
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        assertEquals(1, server.requestsTo("/api/v1/browse").size)

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitServerRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        assertEquals(1, server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        assertEquals(
            "Back from detail must not reload the settled browse page",
            1,
            server.requestsTo("/api/v1/browse").size
        )

        harness.selectTab(PrimaryDestination.Home)
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        assertEquals(
            "Switching tabs must retain the browse page without another request",
            1,
            server.requestsTo("/api/v1/browse").size
        )

        scenario.recreate()
        composeRule.waitForIdle()
        harness.idleMainLooper()
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        assertEquals(
            "Recreation must restore the browse page without another request",
            1,
            server.requestsTo("/api/v1/browse").size
        )
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet library hub keeps rail cover card and discover targets in bounds`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        val title = composeRule.onNode(
            hasText(context.getString(R.string.navigation_library)) and
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                    androidx.compose.ui.semantics.SemanticsProperties.Heading
                )
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val card = composeRule.onNodeWithTag("library-cover")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "wide tablet library title outside bounds: $title vs $root",
            title.top >= root.top - 1f &&
                title.bottom <= root.bottom + 1f &&
                title.left >= rail.right - 1f &&
                title.right <= root.right + 1f
        )
        assertTrue(
            "wide tablet library card outside rail-safe bounds: $card vs rail=$rail",
            card.left >= rail.right - 1f &&
                card.right <= root.right - 24f * density + 1f &&
                card.top >= root.top - 1f &&
                card.bottom <= root.bottom + 1f
        )
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        val favorite = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "wide tablet discover tile outside bounds: $favorite vs $root",
            favorite.left >= rail.right - 1f &&
                favorite.right <= root.right + 1f &&
                favorite.top >= root.top - 1f &&
                favorite.bottom <= root.bottom + 1f
        )
        assertEquals(1, server.requestsTo("/api/v1/home").size)
        harness.assertRequestContract()
    }

    @Test
    fun `back pops active stack returns home and reselect pops active tab root`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)

        harness.selectTab(PrimaryDestination.Search)
        harness.awaitSignedInText(context.getString(R.string.search_initialTitle))
        harness.pressBack(scenario)
        harness.assertHomeTitleVisible()

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Home)
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertDoesNotExist()
        harness.assertRequestContract()
    }

    @Test
    fun `selected destination and retained state survive activity recreation`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)

        harness.selectTab(PrimaryDestination.Search)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("arrival")
        composeRule.waitForIdle()
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")

        scenario.recreate()
        composeRule.waitForIdle()
        harness.idleMainLooper()
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        harness.awaitSignedInText("Movies")
        harness.selectTab(PrimaryDestination.Search)
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        assertEquals(
            "Recreation should retain the shared Home load",
            1,
            server.requestsTo("/api/v1/home").size
        )
        harness.assertRequestContract()
    }

    @Test
    fun `signing out clears retained tab stacks before the next sign in`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)

        harness.selectTab(PrimaryDestination.Account)
        harness.awaitSignedInText(context.getString(R.string.account_title))
        harness.awaitAccountSectionsLoaded()
        harness.scrollToText(context.getString(R.string.common_signOut))
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).performClick()
        val dialogTitle = context.getString(R.string.account_signOutTitle)
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(context.getString(R.string.account_signOutConfirm))
            .performClick()
        harness.awaitLogin()
        harness.awaitServerRequest("/api/v1/auth/logout")

        harness.signInThroughForm()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertDoesNotExist()
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet item detail keeps title and primary action in first viewport`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("item-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithTag("item-detail-play")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("item-detail-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "wide tablet backdrop must stay bounded: $backdrop vs $root",
            backdrop.height <= root.height * 0.5f
        )
        assertTrue(
            "wide tablet play target too small: $play",
            play.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        assertTrue("title outside first viewport: $title", title.bottom <= root.bottom + 1f)
        assertTrue("play outside first viewport: $play", play.bottom <= root.bottom + 1f)
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `compact landscape item detail keeps title and primary action in first viewport`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("item-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithTag("item-detail-play")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("item-detail-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact landscape backdrop must stay bounded: $backdrop vs $root",
            backdrop.height <= root.height * 0.55f
        )
        assertTrue(
            "compact landscape play target too small: $play",
            play.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        assertTrue("title outside first viewport: $title", title.bottom <= root.bottom + 1f)
        assertTrue("play outside first viewport: $play", play.bottom <= root.bottom + 1f)
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )
        harness.assertRequestContract()
    }

    @Test
    fun `show detail navigates through season and episode and restores stacks on back`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellSeriesFixtures.SHOW_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.SHOW_TITLE).performClick()
        harness.awaitSignedInText(ShellSeriesFixtures.SHOW_TITLE)
        assertEquals(
            1,
            server.requestsTo("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}").size
        )

        harness.scrollToText(ShellSeriesFixtures.SEASON_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.SEASON_TITLE).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasTestTag("season-detail-scroll"))
                .fetchSemanticsNodes().isNotEmpty()
        }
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

        harness.scrollToText(ShellSeriesFixtures.EPISODE_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.EPISODE_TITLE).performClick()
        harness.awaitSignedInText(ShellSeriesFixtures.EPISODE_TITLE)
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellSeriesFixtures.EPISODE_ID}").size
        )

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasTestTag("season-detail-scroll"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(
            "Returning to the season must not reload it",
            1,
            server.requestsTo("/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}").size
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        harness.awaitSignedInText(ShellSeriesFixtures.SHOW_TITLE)
        assertEquals(
            "Returning to the show must not reload it",
            1,
            server.requestsTo("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}").size
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet show detail keeps title action and season selection reachable`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellSeriesFixtures.SHOW_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.SHOW_TITLE).performClick()
        harness.awaitSignedInText(ShellSeriesFixtures.SHOW_TITLE)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val back = composeRule.onNodeWithTag("show-detail-back")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        listOf(title, action, back).forEach { bounds ->
            assertTrue(
                "wide tablet show control outside first viewport: $bounds vs $root",
                bounds.top >= root.top - 1f &&
                    bounds.bottom <= root.bottom + 1f &&
                    bounds.left >= root.left - 1f &&
                    bounds.right <= root.right + 1f
            )
        }
        harness.scrollToText(ShellSeriesFixtures.SEASON_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.SEASON_TITLE)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasTestTag("season-detail-scroll"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(
            1,
            server.requestsTo("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}").size
        )
        assertEquals(
            1,
            server.requestsTo("/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}").size
        )
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape show detail keeps rail back and action in first viewport`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellSeriesFixtures.SHOW_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.SHOW_TITLE).performClick()
        harness.awaitSignedInText(ShellSeriesFixtures.SHOW_TITLE)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val back = composeRule.onNodeWithTag("show-detail-back")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        listOf(title, action, back).forEach { bounds ->
            assertTrue(
                "compact landscape show control outside first viewport: $bounds vs $root",
                bounds.top >= root.top - 1f &&
                    bounds.bottom <= root.bottom + 1f &&
                    bounds.left >= root.left - 1f &&
                    bounds.right <= root.right + 1f
            )
        }
        assertEquals(
            1,
            server.requestsTo("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}").size
        )
        harness.assertRequestContract()
    }

    @Test
    fun `search result navigation retains query scope results and scroll`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Search)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("search-field").performTextInput("arrival")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-submit").performClick()
        harness.awaitServerRequest("/api/v1/search")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            harness.showsText(context.getString(R.string.search_resultCount, 10L))
        }
        composeRule.onNodeWithTag("search-scope-all").assertIsSelected()
        val firstSearch = server.requestsTo("/api/v1/search").single()
        assertTrue(
            "Search must send q without an unsupported type filter: ${firstSearch.target}",
            firstSearch.target.contains("q=arrival") &&
                !firstSearch.target.contains("type=")
        )

        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText(ShellWireFixtures.ITEM_TITLE))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE)
            .assertIsDisplayed()
            .performClick()
        harness.awaitServerRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            harness.showsText(ShellWireFixtures.ITEM_TITLE)
        }
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-all").assertIsSelected()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        assertEquals(
            "Returning from detail must not repeat the settled search",
            1,
            server.requestsTo("/api/v1/search").size
        )

        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
        harness.selectTab(PrimaryDestination.Search)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            harness.showsText(ShellWireFixtures.ITEM_TITLE)
        }
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-all").assertIsSelected()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            server.requestsTo("/api/v1/search").size == 1
        }

        composeRule.onNodeWithTag("search-scope-movies").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            server.requestsTo("/api/v1/search").size >= 2
        }
        val scopedSearch = server.requestsTo("/api/v1/search")[1]
        assertTrue(
            "Movies scope must send the server movie type: ${scopedSearch.target}",
            scopedSearch.target.contains("q=arrival") &&
                scopedSearch.target.contains("type=movie")
        )
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            harness.showsText(context.getString(R.string.search_resultCount, 9L))
        }
        composeRule.onNodeWithTag("search-scope-movies").assertIsSelected()
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()

        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
        harness.selectTab(PrimaryDestination.Search)
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-movies").assertIsSelected()
        composeRule.onNodeWithText("Harbor Result 1").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            server.requestsTo("/api/v1/search").size == 2
        }
        harness.assertRequestContract()
    }

    @Test
    fun `search people scope shows people without media paging or type filter`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Search)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("search-field").performTextInput("arrival")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-submit").performClick()
        harness.awaitServerRequest("/api/v1/search")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            harness.showsText(context.getString(R.string.search_resultCount, 10L))
        }

        composeRule.onNodeWithTag("search-scope-people").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            harness.idleMainLooper()
            server.requestsTo("/api/v1/search").size >= 2
        }
        val peopleSearch = server.requestsTo("/api/v1/search")[1]
        assertTrue(
            "People scope must request the unfiltered server search: ${peopleSearch.target}",
            peopleSearch.target.contains("q=arrival") &&
                !peopleSearch.target.contains("type=")
        )
        harness.awaitSignedInText(ShellWireFixtures.SEARCH_PERSON_NAME)
        composeRule.onNodeWithText(ShellWireFixtures.SEARCH_PERSON_NAME)
            .assertIsDisplayed()
            .assert(hasClickAction())
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 1L))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("search-load-more").assertDoesNotExist()
        assertTrue(
            "People scope must hide media results",
            composeRule.onAllNodesWithText("Harbor Result 1").fetchSemanticsNodes().isEmpty()
        )
        harness.assertRequestContract()
    }
}

/**
 * Shared Robolectric shell fixture harness for tests that launch the real
 * mobile MainActivity. It owns process isolation, persisted session fixtures,
 * WorkManager setup and shared Compose wait helpers.
 */
internal class ProductionShellTestHarness(private val composeRule: ComposeTestRule) {
    private val previousLocale = Locale.getDefault()
    private val previousLocaleList = LocaleList.getDefault()
    private val previousEffectiveLocale = AppLocaleRuntime.effectiveLocale
    private val previousTheme = MarinerThemeRuntime.current
    val context: Context = ApplicationProvider.getApplicationContext()
    private val previousResourceLocale = context.resources.configuration.locales[0]
    val server = ShellFixtureServer().start()
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()

    fun setUp() {
        TestAndroidKeyStore.install()
        initializeWorkManagerForTestProcess()
        clearStoredPreferences()
        isolateSharedImageLoader()
        MarinerThemeRuntime.reset()
        Locale.setDefault(Locale.US)
        LocaleList.setDefault(LocaleList(Locale.US))
        AppLocaleRuntime.effectiveLocale = null
    }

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
        attempt { DownloadWorkRuntimeRegistry.clear() }
        attempt { TestAndroidKeyStore.uninstall() }
        attempt {
            MarinerThemeRuntime.reset()
            MarinerThemeRuntime.apply(previousTheme, cache = false)
        }
        attempt { AppLocaleRuntime.effectiveLocale = previousEffectiveLocale }
        attempt { Locale.setDefault(previousLocale) }
        attempt { LocaleList.setDefault(previousLocaleList) }
        attempt {
            (context.applicationContext as? MarinerLocaleResources)
                ?.applyLocaleResources(previousResourceLocale)
        }
        attempt { verifyIsolationRestored() }
        if (failures.isNotEmpty()) {
            val first = failures.first()
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    fun persistSignedInSession() {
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
    }

    private fun initializeWorkManagerForTestProcess() {
        if (WorkManager.isInitialized()) return
        // Robolectric does not run the manifest WorkManagerInitializer provider.
        // A process-lifetime bounded daemon executor keeps the WorkManager
        // singleton usable and lets idle worker threads expire.
        val executor = ThreadPoolExecutor(
            0,
            1,
            1L,
            TimeUnit.SECONDS,
            LinkedBlockingQueue()
        ) { runnable ->
            Thread(runnable, "shell-smoke-work-manager").apply { isDaemon = true }
        }
        WorkManager.initialize(
            context,
            Configuration.Builder()
                .setExecutor(executor)
                .setTaskExecutor(executor)
                .build()
        )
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
            "App locale override leaked across tests",
            previousEffectiveLocale,
            AppLocaleRuntime.effectiveLocale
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
        assertNull(
            "Download work runtime leaked across tests",
            DownloadWorkRuntimeRegistry.current()
        )
        val application = context.applicationContext
        val resourcesLocale = application.resources.configuration.locales[0]
        assertEquals(
            "App locale resources leaked across tests",
            previousResourceLocale,
            resourcesLocale
        )
    }

    fun idleMainLooper() {
        repeat(4) {
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /**
     * Waits on Robolectric's paused main looper: Compose's waitUntil sleeps on
     * the test thread without draining queued main-thread continuations, so
     * server-facing waits must idle the looper on each poll.
     */
    private fun awaitMainLooperCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            idleMainLooper()
            condition()
        }
    }

    fun awaitServerRequest(path: String) {
        awaitMainLooperCondition { server.requestsTo(path).isNotEmpty() }
    }

    fun awaitThemeBootCompleted() {
        val themeStore = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ThemeRuntimeEntryPoint::class.java
        ).themeStore()
        try {
            awaitMainLooperCondition {
                server.requestsTo("/api/v1/theme/boot.js").isNotEmpty() &&
                    themeStore.state.value.bootSettled
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for theme boot completion; " +
                    "requests=${server.requestTargets()}; " +
                    "bootSettled=${themeStore.state.value.bootSettled}; " +
                    "bootLoading=${themeStore.state.value.bootLoading}",
                error
            )
        }
        idleMainLooper()
    }

    fun awaitEventStreamOpens(minimum: Int) {
        try {
            awaitMainLooperCondition { server.eventStreamOpenCount >= minimum }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for $minimum authenticated viewer event stream(s); " +
                    "opened=${server.eventStreamOpenCount}; " +
                    "requests=${server.requestTargets()}",
                error
            )
        }
        assertTrue(
            "Expected at least $minimum authenticated viewer event stream(s); " +
                "opened=${server.eventStreamOpenCount}",
            server.eventStreamOpenCount >= minimum
        )
    }

    private fun clearStoredPreferences() {
        runBlocking {
            SessionStorageFactory.createSessionPersistence(context).clear()
            SessionStorageFactory.createServerAddressPreferences(context).clear()
            SessionStorageFactory.createAppLanguagePreferences(context).clear()
            SessionStorageFactory.createThemeCachePreferences(context).clear()
        }
    }

    fun selectTab(destination: PrimaryDestination) {
        composeRule.onNodeWithTag("nav-tab-${destination.name}")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
    }

    fun assertPrimaryDestinationsVisible() {
        PrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.name}").assertIsDisplayed()
        }
    }

    fun assertHomeTitleVisible() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(
                hasText(context.getString(R.string.home_title)) and
                    androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                        androidx.compose.ui.semantics.SemanticsProperties.Heading
                    )
            ).fetchSemanticsNodes().isNotEmpty()
        }
    }

    fun assertRequestContract() {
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

    fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also { scenarios += it }

    fun signInThroughForm() {
        awaitLogin()
        val continueLabel = context.getString(R.string.login_continue)
        if (composeRule.onAllNodesWithText(continueLabel).fetchSemanticsNodes().isNotEmpty()) {
            val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
                .performScrollTo()
            serverField.performTextClearance()
            serverField.performTextInput(server.baseUrl())
            composeRule.waitForIdle()
            composeRule.onNodeWithText(continueLabel)
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            composeRule.waitForIdle()
        }
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextInput(ShellWireFixtures.USERNAME)
        fields[1].performScrollTo().performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
    }

    fun pressBack(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        idleMainLooper()
    }

    fun awaitLogin() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            showsText(context.getString(R.string.login_title))
        }
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
    }

    fun awaitHomeItem(text: String, allowTransientLogin: Boolean = false) {
        awaitCondition(
            description = text,
            allowTransientLogin = allowTransientLogin,
            condition = {
                if (showsText(text)) return@awaitCondition true
                if (hasScrollable()) {
                    runCatching {
                        composeRule.onAllNodes(hasScrollAction())[0]
                            .performScrollToNode(hasText(text))
                    }
                    return@awaitCondition showsText(text)
                }
                false
            }
        )
        scrollToText(text)
    }

    fun scrollToText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            if (showsText(text)) return@waitUntil true
            if (hasScrollable()) {
                runCatching {
                    composeRule.onAllNodes(hasScrollAction())[0]
                        .performScrollToNode(hasText(text))
                }
                return@waitUntil showsText(text)
            }
            false
        }
        composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    fun awaitSignedInText(text: String, allowTransientLogin: Boolean = false) {
        awaitCondition(
            description = text,
            allowTransientLogin = allowTransientLogin,
            condition = { showsText(text) }
        )
        composeRule.onAllNodesWithText(text)[0].assertIsDisplayed()
    }

    fun awaitAccountSectionsLoaded() {
        val settled = listOf(
            context.getString(R.string.account_statsEmpty),
            context.getString(R.string.account_devicesEmpty),
            context.getString(R.string.account_sessionsEmpty),
            ShellWireFixtures.THEME_NAME
        )
        try {
            awaitMainLooperCondition { settled.all(::showsText) }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for account sections to load; " +
                    "missing=${settled.filterNot(::showsText)}; " +
                    "requests=${server.requestTargets()}",
                error
            )
        }
    }

    private fun awaitCondition(
        description: String,
        allowTransientLogin: Boolean,
        condition: () -> Boolean
    ) {
        val loginTitle = context.getString(R.string.login_title)
        val connectText = context.getString(R.string.login_connect)
        val sessionNotices = listOf(
            R.string.login_sessionExpired,
            R.string.login_sessionNotSaved,
            R.string.login_sessionRestoreFailed,
            R.string.login_signOutClearFailed
        ).map(context::getString)
        var failure: AssertionError? = null
        try {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                if (condition()) return@waitUntil true
                val notice = sessionNotices.firstOrNull(::showsText)
                if (notice != null) {
                    failure = AssertionError(
                        "Unexpected session notice on login screen while waiting for " +
                            "'$description': '$notice'; requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                val loginVisible = showsText(loginTitle)
                val loginReady = showsText(connectText)
                val bounced = loginVisible && (loginReady || !allowTransientLogin)
                if (bounced) {
                    failure = AssertionError(
                        "Unexpected login bounce while waiting for '$description'; " +
                            "requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                false
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for '$description'; requests=${server.requestTargets()}; " +
                    "unexpected=${server.unexpectedRequests}",
                error
            )
        }
        failure?.let { throw it }
    }

    fun showsText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun hasScrollable(): Boolean = runCatching {
        composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
}
