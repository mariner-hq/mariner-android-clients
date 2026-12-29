package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.ItemDetailRoute
import blue.mariner.mariner.discovery.ItemDetailViewModel
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleItemDetail
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationViewModel
import blue.mariner.mariner.navigation.PrimaryDestination
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class PlaybackNavigationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `playback destination persists fields and round trips through saved state`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        val playback = DiscoveryDestination.Playback("item 1/ä", "My | Title: 2")
        first.navigate(DiscoveryDestination.ItemDetail("item 1/ä"))
        first.navigate(playback)

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(
            listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ItemDetail("item 1/ä"),
                playback
            ),
            restored.uiState.value.backStack
        )
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.ItemDetail("item 1/ä"), restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Home, restored.uiState.value.current)
    }

    @Test
    fun `playback destination keys distinguish items and only depend on item id`() {
        assertEquals(
            DiscoveryDestination.Playback("item-1", "Arrival").key,
            DiscoveryDestination.Playback("item-1", "Renamed").key
        )
        assertNotEquals(
            DiscoveryDestination.Playback("item-1", "Arrival").key,
            DiscoveryDestination.Playback("item-2", "Arrival").key
        )
        assertEquals("playback:item-1", DiscoveryDestination.Playback("item-1", "Arrival").key)
    }
}

@RunWith(RobolectricTestRunner::class)
class PlaybackRouteNavigationTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "w600dp-h1600dp")
    fun `play action navigates to playback screen and close returns to detail`() {
        val discoveryGateway = FakeDiscoveryGateway()
        discoveryGateway.itemHandler = { sampleItemDetail(it) }
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(DiscoveryDestination.ItemDetail("item-1"))
        val itemViewModel = ItemDetailViewModel(
            discoveryGateway = discoveryGateway,
            sessionGateway = session,
            contentMapper = DiscoveryContentMapper(context),
            errorMessages = MarinerErrorMessages(context),
            partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
            partyDiscovery = blue.mariner.mariner.party.FakePartyDiscovery()
        )
        val playbackGateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val playbackViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = playbackGateway,
            session = session,
            engine = engine
        )

        composeRule.setContent {
            MarinerTheme {
                PlaybackNavigationHarness(
                    navigation = navigation,
                    itemViewModel = itemViewModel,
                    playbackViewModel = playbackViewModel
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_play)).performClick()
        composeRule.waitForIdle()

        assertEquals(
            DiscoveryDestination.Playback("item-1", "Arrival"),
            navigation.uiState.value.current
        )
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            engine.prepares.size == 1
        }
        assertEquals(PlaybackMode.Direct, playbackViewModel.uiState.value.mode)
        composeRule.onNodeWithText(context.getString(R.string.playback_loading))
            .assertIsDisplayed()
        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            playbackViewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeDirect))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .performClick()
        composeRule.waitForIdle()

        assertEquals(DiscoveryDestination.ItemDetail("item-1"), navigation.uiState.value.current)
        assertEquals(1, engine.releaseCount)
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.detail_overview))
            .assertIsDisplayed()
    }

    @Composable
    private fun PlaybackNavigationHarness(
        navigation: DiscoveryNavigationViewModel,
        itemViewModel: ItemDetailViewModel,
        playbackViewModel: PlaybackViewModel
    ) {
        val state by navigation.uiState.collectAsStateWithLifecycle()
        when (val destination = state.current) {
            is DiscoveryDestination.ItemDetail -> ItemDetailRoute(
                itemId = destination.itemId,
                onBack = { navigation.back() },
                onPlay = { itemId, title ->
                    navigation.navigate(DiscoveryDestination.Playback(itemId, title))
                },
                viewModel = itemViewModel
            )
            is DiscoveryDestination.Playback -> PlaybackRoute(
                itemId = destination.itemId,
                title = destination.title,
                onBack = { navigation.back() },
                viewModel = playbackViewModel
            )
            else -> Box {}
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class PlaybackStateRetentionTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `playback view model state survives destination retention and releases on store clear`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
            val session = FakeSessionGateway()
            val engine = FakePlaybackEngine()
            val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
            navigation.navigate(DiscoveryDestination.Playback("item-1", "Arrival"))
            val playback = DiscoveryDestination.Playback("item-1", "Arrival")
            val owner = navigation.ownerFor(PrimaryDestination.Home, playback)
            val playbackViewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                session = session,
                engine = engine,
                owner = owner
            )
            val factory = object : ViewModelProvider.Factory {
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    assertTrue(modelClass.isAssignableFrom(PlaybackViewModel::class.java))
                    val viewModel: androidx.lifecycle.ViewModel = playbackViewModel
                    return modelClass.cast(viewModel) ?: error("Could not create view model")
                }
            }
            val viewModel = ViewModelProvider(owner, factory)[PlaybackViewModel::class.java]
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            val recreated = ViewModelProvider(
                navigation.ownerFor(PrimaryDestination.Home, playback),
                factory
            )[PlaybackViewModel::class.java]
            assertEquals(viewModel, recreated)
            recreated.load("item-1", "Arrival")
            assertEquals(1, gateway.technicalInfoRequests.size)
            assertEquals(1, engine.prepares.size)
            assertEquals(PlaybackUiPhase.Ready, recreated.uiState.value.phase)

            engine.positionMs = 20_000L
            navigation.back()
            navigation.retainDestinations(navigation.uiState.value.allDestinationKeys)
            awaitCondition { engine.releaseCount == 1 }
            awaitCondition { gateway.endHlsRequests.size == 1 }
            assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
            assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
            awaitCondition { gateway.updateRequests.isNotEmpty() }
            assertEquals(20.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
        }

    @Test
    fun `sign out clears the playback destination store and releases playback`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(DiscoveryDestination.Playback("item-1", "Arrival"))
        val playback = DiscoveryDestination.Playback("item-1", "Arrival")
        val owner = navigation.ownerFor(PrimaryDestination.Home, playback)
        val playbackViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine,
            owner = owner
        )
        val factory = object : ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                val viewModel: androidx.lifecycle.ViewModel = playbackViewModel
                return modelClass.cast(viewModel) ?: error("Could not create view model")
            }
        }
        val viewModel = ViewModelProvider(owner, factory)[PlaybackViewModel::class.java]
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        session.sessionState.value = null
        navigation.uiState.awaitState { it.backStack == listOf(DiscoveryDestination.Home) }
        awaitCondition { engine.releaseCount == 1 && gateway.endHlsRequests.size == 1 }

        val newOwner = navigation.ownerFor(PrimaryDestination.Home, playback)
        org.junit.Assert.assertNotSame(owner, newOwner)
        assertEquals(1, engine.releaseCount)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
    }
}
