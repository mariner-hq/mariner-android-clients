package blue.mariner.mariner.shell

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.offline.DownloadWorkRuntimeRegistry
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.navigation.PrimaryDestination
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
internal class ProductionShellSmokeTest : ProductionShellFixture() {
    @Test
    fun `sign in opens home detail back and survives activity recreation`() {
        val scenario = harness.launch()
        harness.signInThroughForm(requireServerEntry = true)
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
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
        assertSingleRequest("/api/v1/events")

        val login = server.requestsTo("/api/v1/auth/login").single()
        assertEquals("POST", login.method)
        harness.assertAuthenticated(server.requestsTo("/api/v1/home").single())

        openDetail()
        harness.scrollToText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        harness.scrollToText("A linguist meets visitors.")
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        assertSingleRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")

        tapBack()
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
        assertSingleRequest("/api/v1/auth/login")
        harness.assertRequestContract()
    }

    @Test
    fun `persisted signed in session restores home without showing login`() {
        launchHome()
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertDoesNotExist()
        harness.awaitEventStreamOpens(1)
        assertEquals(
            "Expected one authenticated viewer event stream after session restore",
            1,
            server.eventStreamOpenCount
        )
        assertSingleRequest("/api/v1/events")
        assertTrue(server.requestsTo("/api/v1/auth/login").isEmpty())
        assertTrue(server.requestsTo("/api/v1/auth/me").isNotEmpty())
        assertSingleRequest("/api/v1/home")
        harness.assertRequestContract()
    }

    @Test
    fun `account sign out confirms this account offline copies and returns to login`() {
        launchHome()

        val dialogTitle = openSignOutDialog()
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
        confirmSignOut()
        assertNull(
            runBlocking { SessionStorageFactory.createSessionPersistence(context).read() }
        )
        val logout = server.requestsTo("/api/v1/auth/logout").single()
        assertEquals("POST", logout.method)
        harness.assertAuthenticated(logout)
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
    fun `signing out clears retained tab stacks before the next sign in`() {
        launchHome()
        openDetail()

        openSignOutDialog()
        confirmSignOut()

        harness.signInThroughForm()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertDoesNotExist()
        harness.assertRequestContract()
    }

    private fun openSignOutDialog(): String {
        harness.selectTab(PrimaryDestination.Account)
        harness.awaitSignedInText(context.getString(R.string.account_title))
        harness.awaitAccountSectionsLoaded()
        harness.scrollToText(context.getString(R.string.common_signOut))
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).performClick()

        val dialogTitle = context.getString(R.string.account_signOutTitle)
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        return dialogTitle
    }

    private fun confirmSignOut() {
        composeRule.onNodeWithText(context.getString(R.string.account_signOutConfirm))
            .performClick()
        harness.awaitLogin()
        harness.awaitServerRequest("/api/v1/auth/logout")
    }
}
