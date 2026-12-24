package blue.mariner.mariner.downloads

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.ItemDetailRoute
import blue.mariner.mariner.discovery.ItemDetailViewModel
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleItemDetail
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.home.HomeScreen
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationViewModel
import blue.mariner.mariner.navigation.PrimaryDestination
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadsNavigationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `downloads destinations round trip through saved state and reset on sign out`() = runTest {
        val savedState = SavedStateHandle()
        val session = FakeSessionGateway()
        val first = DiscoveryNavigationViewModel(session, savedState)
        first.navigate(DiscoveryDestination.Downloads)
        first.navigate(DiscoveryDestination.DownloadOptions("item 1/ä", "My | Title: 2"))

        val restored = DiscoveryNavigationViewModel(session, savedState)
        assertEquals(PrimaryDestination.Downloads, restored.uiState.value.selected)
        assertEquals(
            listOf(
                DiscoveryDestination.Downloads,
                DiscoveryDestination.DownloadOptions("item 1/ä", "My | Title: 2")
            ),
            restored.uiState.value.backStack
        )
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Downloads, restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(PrimaryDestination.Home, restored.uiState.value.selected)
        assertEquals(DiscoveryDestination.Home, restored.uiState.value.current)

        restored.navigate(DiscoveryDestination.Downloads)
        session.sessionState.value = null
        restored.uiState.awaitState { it.backStack == listOf(DiscoveryDestination.Home) }
    }

    @Test
    fun `downloads stack survives tab switches and clears on sign out`() = runTest {
        val savedState = SavedStateHandle()
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, savedState)
        val options = DiscoveryDestination.DownloadOptions("item-1", "Arrival")
        navigation.navigate(DiscoveryDestination.Downloads)
        navigation.navigate(options)

        navigation.selectTab(PrimaryDestination.Search)
        assertEquals(PrimaryDestination.Search, navigation.uiState.value.selected)
        navigation.selectTab(PrimaryDestination.Downloads)
        assertEquals(
            listOf(DiscoveryDestination.Downloads, options),
            navigation.uiState.value.backStack
        )
        assertEquals(options, navigation.uiState.value.current)
        assertTrue(navigation.back())
        assertEquals(DiscoveryDestination.Downloads, navigation.uiState.value.current)

        navigation.selectTab(PrimaryDestination.Library)
        navigation.selectTab(PrimaryDestination.Downloads)
        assertEquals(DiscoveryDestination.Downloads, navigation.uiState.value.current)

        navigation.navigate(options)
        navigation.selectTab(PrimaryDestination.Downloads)
        assertEquals(
            "reselecting the active Downloads tab pops it to root",
            listOf(DiscoveryDestination.Downloads),
            navigation.uiState.value.backStack
        )

        navigation.navigate(options)
        session.sessionState.value = null
        navigation.uiState.awaitState {
            it.selected == PrimaryDestination.Home &&
                it.current == DiscoveryDestination.Home &&
                it.stackFor(PrimaryDestination.Downloads) ==
                listOf(DiscoveryDestination.Downloads)
        }
    }

    @Test
    fun `download destination keys distinguish items`() {
        assertEquals("downloads", DiscoveryDestination.Downloads.key)
        assertEquals(
            "download-options:item-1",
            DiscoveryDestination.DownloadOptions("item-1", "Arrival").key
        )
        assertTrue(
            DiscoveryDestination.DownloadOptions("item-1", "A").key !=
                DiscoveryDestination.DownloadOptions("item-2", "A").key
        )
    }
}

@RunWith(RobolectricTestRunner::class)
class DownloadsNavigationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `home downloads action opens downloads and back returns to home`() {
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        val gateway = FakeOfflineDownloadsGateway()
        val downloadsViewModel = DownloadsViewModel(
            sessionGateway = session,
            downloadsGateway = gateway,
            contentMapper = DownloadsContentMapper(context),
            errorMessages = MarinerErrorMessages(context),
            refreshTicker = DownloadsRefreshTicker { emptyFlow() },
            invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus(),
            context = context
        )
        composeRule.setContent {
            MarinerTheme {
                DownloadsNavigationHarness(
                    navigation = navigation,
                    downloadsViewModel = downloadsViewModel
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(DiscoveryDestination.Downloads, navigation.uiState.value.current)
        composeRule.onNodeWithText(context.getString(R.string.downloads_title))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(DiscoveryDestination.Home, navigation.uiState.value.current)
    }

    @Test
    fun `item detail download opens options then downloads and back unwinds the stack`() {
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(DiscoveryDestination.ItemDetail("item-1"))
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val itemViewModel = ItemDetailViewModel(
            discoveryGateway = discovery,
            sessionGateway = session,
            contentMapper = DiscoveryContentMapper(context),
            errorMessages = MarinerErrorMessages(context),
            partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
            partyDiscovery = blue.mariner.mariner.party.FakePartyDiscovery()
        )
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
        val optionsViewModel = DownloadOptionsViewModel(
            sessionGateway = session,
            downloadsGateway = gateway,
            optionsMapper = DownloadOptionsMapper(context),
            contentMapper = DownloadsContentMapper(context),
            errorMessages = MarinerErrorMessages(context)
        )
        val downloadsViewModel = DownloadsViewModel(
            sessionGateway = session,
            downloadsGateway = gateway,
            contentMapper = DownloadsContentMapper(context),
            errorMessages = MarinerErrorMessages(context),
            refreshTicker = DownloadsRefreshTicker { emptyFlow() },
            invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus(),
            context = context
        )
        composeRule.setContent {
            MarinerTheme {
                DownloadsNavigationHarness(
                    navigation = navigation,
                    downloadsViewModel = downloadsViewModel,
                    itemViewModel = itemViewModel,
                    optionsViewModel = optionsViewModel
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText("Arrival")
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.detail_downloadItem, "Arrival")
        ).performClick()
        composeRule.waitForIdle()
        assertEquals(
            DiscoveryDestination.DownloadOptions("item-1", "Arrival"),
            navigation.uiState.value.current
        )
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasContentDescription(
                    context.getString(R.string.downloads_optionsOpenDownloadsDescription)
                )
            ).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(
                    androidx.compose.ui.test.hasContentDescription(
                        context.getString(R.string.downloads_optionsSubmitDescription, "Arrival")
                    )
                ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsOpenDownloadsDescription)
        ).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(DiscoveryDestination.Downloads, navigation.uiState.value.current)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            DiscoveryDestination.DownloadOptions("item-1", "Arrival"),
            navigation.uiState.value.current
        )
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(DiscoveryDestination.ItemDetail("item-1"), navigation.uiState.value.current)
    }

    @Composable
    private fun DownloadsNavigationHarness(
        navigation: DiscoveryNavigationViewModel,
        downloadsViewModel: DownloadsViewModel,
        itemViewModel: ItemDetailViewModel? = null,
        optionsViewModel: DownloadOptionsViewModel? = null
    ) {
        val state by navigation.uiState.collectAsStateWithLifecycle()
        when (val destination = state.current) {
            DiscoveryDestination.Home -> HomeScreen(
                state = HomeUiState(
                    displayName = "Alex",
                    state = HomeState.Error(context.getString(R.string.errors_offline))
                ),
                onRetry = {},
                onRefresh = {},
                onOpenDownloads = { navigation.navigate(DiscoveryDestination.Downloads) }
            )
            is DiscoveryDestination.ItemDetail -> if (itemViewModel != null) {
                ItemDetailRoute(
                    itemId = destination.itemId,
                    onBack = { navigation.back() },
                    onDownload = { itemId, title ->
                        navigation.navigate(DiscoveryDestination.DownloadOptions(itemId, title))
                    },
                    viewModel = itemViewModel
                )
            } else {
                Box(Modifier)
            }
            is DiscoveryDestination.DownloadOptions -> if (optionsViewModel != null) {
                DownloadOptionsRoute(
                    itemId = destination.itemId,
                    title = destination.title,
                    onBack = { navigation.back() },
                    onOpenDownloads = {
                        navigation.navigate(DiscoveryDestination.Downloads)
                    },
                    viewModel = optionsViewModel
                )
            } else {
                Box(Modifier)
            }
            DiscoveryDestination.Downloads -> DownloadsRoute(
                onBack = { navigation.back() },
                onPlayLocal = { itemId, title ->
                    navigation.navigate(DiscoveryDestination.Playback(itemId, title))
                },
                viewModel = downloadsViewModel
            )
            else -> Box(Modifier)
        }
    }
}
