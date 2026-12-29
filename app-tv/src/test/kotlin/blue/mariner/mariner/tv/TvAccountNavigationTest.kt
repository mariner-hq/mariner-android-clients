package blue.mariner.mariner.tv

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.navigation.TvDestination
import blue.mariner.mariner.tv.navigation.TvNavigationViewModel
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class TvNavigationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `navigate back and root back behavior`() = runTest {
        val viewModel = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
        assertEquals(TvDestination.Home, viewModel.uiState.value.current)
        assertFalse(viewModel.uiState.value.canGoBack)
        assertFalse(viewModel.back())

        viewModel.navigate(TvDestination.Browse)
        viewModel.navigate(TvDestination.ItemDetail("item-1"))
        viewModel.navigate(TvDestination.Playback("item-1", "Arrival"))
        assertEquals(TvDestination.Playback("item-1", "Arrival"), viewModel.uiState.value.current)
        assertTrue(viewModel.back())
        assertEquals(TvDestination.ItemDetail("item-1"), viewModel.uiState.value.current)
        assertTrue(viewModel.back())
        assertEquals(TvDestination.Browse, viewModel.uiState.value.current)
        assertTrue(viewModel.back())
        assertEquals(TvDestination.Home, viewModel.uiState.value.current)
        assertFalse(viewModel.back())
    }

    @Test
    fun `navigate ignores duplicate current destination and persists encoded back stack`() =
        runTest {
            val saved = SavedStateHandle()
            val viewModel = TvNavigationViewModel(FakeTvSessionGateway(), saved)
            viewModel.navigate(TvDestination.Search)
            viewModel.navigate(TvDestination.Search)
            assertEquals(listOf(TvDestination.Search), viewModel.uiState.value.backStack)
            viewModel.navigate(TvDestination.SeasonDetail("season-1"))
            viewModel.navigate(TvDestination.ShowDetail("show|1"))
            viewModel.navigate(TvDestination.Playback("item 1", "Title / One"))

            val restored = TvNavigationViewModel(FakeTvSessionGateway(), saved)
            assertEquals(TvPrimaryDestination.Search, restored.uiState.value.selected)
            assertEquals(
                listOf(
                    TvDestination.Search,
                    TvDestination.SeasonDetail("season-1"),
                    TvDestination.ShowDetail("show|1"),
                    TvDestination.Playback("item 1", "Title / One")
                ),
                restored.uiState.value.backStack
            )
            assertEquals(
                listOf(TvDestination.Home),
                restored.uiState.value.stackFor(TvPrimaryDestination.Home)
            )
        }

    @Test
    fun `session change resets stack clears destination stores and bumps epoch`() = runTest {
        val sessionGateway = FakeTvSessionGateway()
        val viewModel = TvNavigationViewModel(sessionGateway, SavedStateHandle())
        viewModel.navigate(TvDestination.Account)
        val owner: ViewModelStoreOwner = viewModel.ownerFor("account")
        val another = viewModel.ownerFor("account")
        assertSame(owner, another)
        val retained = viewModel.ownerFor("other")
        assertNotSame(owner, retained)
        viewModel.retainDestinations(setOf("account"))
        assertNotSame(retained, viewModel.ownerFor("other"))
        assertEquals(TvDestination.Account, viewModel.uiState.value.current)
        assertEquals(TvPrimaryDestination.Account, viewModel.uiState.value.selected)

        sessionGateway.sessionState.value = testTvSession(userId = "user-2", username = "sam")
        val state = viewModel.uiState.awaitTvState { it.current == TvDestination.Home }
        assertEquals(listOf(TvDestination.Home), state.backStack)
        assertEquals(1L, state.sessionEpoch)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvAccountScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `account shows profile role persona content limit and sign out confirmation`() {
        var signOuts = 0
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = TvSignedInProfile(
                        displayName = "Alex",
                        username = "alex",
                        serverUrl = "https://media.example.com",
                        isAdmin = true,
                        personaKind = "kid",
                        maxContentRating = "PG"
                    ),
                    onSignOut = { signOuts += 1 },
                    onBack = { backs += 1 }
                )
            }
        }
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithText("alex").assertIsDisplayed()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        val name = composeRule.onNodeWithText("Alex").fetchSemanticsNode().boundsInRoot
        val server = composeRule.onNodeWithText("https://media.example.com")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("profile and metadata occupy separate columns", name.right < server.left)
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_administrator))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_adminBadge))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_kindKid))
            .assertIsDisplayed()
        composeRule.onNodeWithText("PG").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
            .assertIsFocused()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_staySignedIn))
            .assertIsFocused()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
            .assertIsFocused()
        assertEquals(0, signOuts)

        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut)).performClick()
        assertEquals(1, signOuts)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertDoesNotExist()
        assertEquals(0, backs)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `system back cancels sign out confirmation before popping account`() {
        val owner = BackDispatcherFixture()
        var backs = 0
        val profile = TvSignedInProfile(
            displayName = "Alex",
            username = "alex",
            serverUrl = "https://media.example.com",
            isAdmin = false,
            personaKind = "standard",
            maxContentRating = null
        )
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    BackHandler { backs += 1 }
                    TvAccountScreen(
                        profile = profile,
                        onSignOut = {},
                        onBack = { backs += 1 }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_staySignedIn))
            .assertIsFocused()
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
            .assertIsFocused()
        assertEquals(0, backs)
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, backs)
    }

    @Test
    fun `account shows viewer and no limit profile fields`() {
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = TvSignedInProfile(
                        displayName = "Alex",
                        username = "alex",
                        serverUrl = "http://localhost:8096",
                        isAdmin = false,
                        personaKind = "standard",
                        maxContentRating = null
                    ),
                    onSignOut = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_viewer))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_noLimit))
            .assertIsDisplayed()
    }
}
