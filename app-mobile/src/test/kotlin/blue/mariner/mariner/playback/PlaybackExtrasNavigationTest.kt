package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.ItemDetailRoute
import blue.mariner.mariner.discovery.ItemDetailViewModel
import blue.mariner.mariner.discovery.sampleItemDetail
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationViewModel
import blue.mariner.mariner.subtitles.SubtitleManagementScreen
import blue.mariner.mariner.subtitles.SubtitleManagementViewModel
import blue.mariner.mariner.subtitles.SubtitleTracksState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackExtrasNavigationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `subtitle management destination round trips through saved state`() = runTest {
        val savedState = SavedStateHandle()
        val session = FakeSessionGateway()
        val first = DiscoveryNavigationViewModel(session, savedState)
        first.navigate(DiscoveryDestination.ItemDetail("ep-1"))
        first.navigate(DiscoveryDestination.SubtitleManagement("item 1/ä", "My | Title: 2"))

        val restored = DiscoveryNavigationViewModel(session, savedState)
        assertEquals(
            listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ItemDetail("ep-1"),
                DiscoveryDestination.SubtitleManagement("item 1/ä", "My | Title: 2")
            ),
            restored.uiState.value.backStack
        )
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.ItemDetail("ep-1"), restored.uiState.value.current)
    }

    @Test
    fun `subtitle management keys distinguish items`() {
        assertEquals("subtitles:item-1", DiscoveryDestination.SubtitleManagement("item-1", "A").key)
        assertEquals(
            DiscoveryDestination.SubtitleManagement("item-1", "A").key,
            DiscoveryDestination.SubtitleManagement("item-1", "B").key
        )
        assertTrue(
            DiscoveryDestination.SubtitleManagement("item-1", "A").key !=
                DiscoveryDestination.SubtitleManagement("item-2", "A").key
        )
    }

    @Test
    fun `replace current playback swaps next item and preserves back behavior`() = runTest {
        val savedState = SavedStateHandle()
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, savedState)
        navigation.navigate(DiscoveryDestination.ItemDetail("ep-1"))
        navigation.navigate(DiscoveryDestination.Playback("ep-1", "Episode One"))
        navigation.replaceCurrent(DiscoveryDestination.Playback("ep-2", "Episode Two"))

        assertEquals(
            listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ItemDetail("ep-1"),
                DiscoveryDestination.Playback("ep-2", "Episode Two")
            ),
            navigation.uiState.value.backStack
        )
        val restored = DiscoveryNavigationViewModel(session, savedState)
        assertEquals(navigation.uiState.value.backStack, restored.uiState.value.backStack)
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.ItemDetail("ep-1"), restored.uiState.value.current)

        navigation.replaceCurrent(DiscoveryDestination.Playback("ep-2", "Episode Two"))
        assertEquals(3, navigation.uiState.value.backStack.size)
    }
}

@RunWith(RobolectricTestRunner::class)
class PlaybackExtrasNavigationTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `item detail subtitles button opens management and back returns to detail`() {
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
        val subtitleGateway = FakePlaybackGateway()
        subtitleGateway.subtitlesHandler = { emptyList() }
        val subtitleViewModel = SubtitleManagementViewModel(
            playbackGateway = subtitleGateway,
            sessionGateway = session,
            errorMessages = MarinerErrorMessages(context)
        )
        subtitleViewModel.load("item-1", "Arrival")

        composeRule.setContent {
            MarinerTheme {
                SubtitlesNavigationHarness(
                    navigation = navigation,
                    itemViewModel = itemViewModel,
                    subtitleViewModel = subtitleViewModel
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasContentDescription(
                    context.getString(R.string.subtitles_manageDescription, "Arrival")
                )
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.subtitles_manageDescription, "Arrival")
        ).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(
            DiscoveryDestination.SubtitleManagement("item-1", "Arrival"),
            navigation.uiState.value.current
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_title))
            .assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            subtitleViewModel.uiState.value.tracks is SubtitleTracksState.Loaded
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(DiscoveryDestination.ItemDetail("item-1"), navigation.uiState.value.current)
    }

    @Test
    fun `playback settings opens subtitle management and next up replaces playback destination`() {
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(DiscoveryDestination.ItemDetail("ep-1"))
        navigation.navigate(DiscoveryDestination.Playback("ep-1", "Episode One"))
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "en", language = "en"))
        }
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("ep-2", "Episode Two"))
        }
        val engine = FakePlaybackEngine()
        val playbackViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )
        composeRule.setContent {
            MarinerTheme {
                PlaybackExtrasHarness(navigation, playbackViewModel)
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            playbackViewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesManage))
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(
            DiscoveryDestination.SubtitleManagement("ep-1", "Episode One"),
            navigation.uiState.value.current
        )
        navigation.back()
        composeRule.waitForIdle()
        assertEquals(
            DiscoveryDestination.Playback("ep-1", "Episode One"),
            navigation.uiState.value.current
        )
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            playbackViewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        engine.emit(PlaybackEngineEvent.Ended)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            playbackViewModel.uiState.value.extras.nextUp?.itemId == "ep-2"
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_nextUpPlayDescription, "Episode Two")
        ).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(
            DiscoveryDestination.Playback("ep-2", "Episode Two"),
            navigation.uiState.value.current
        )
        assertEquals(
            listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ItemDetail("ep-1"),
                DiscoveryDestination.Playback("ep-2", "Episode Two")
            ),
            navigation.uiState.value.backStack
        )
        composeRule.onNodeWithText("Playback: Episode Two").assertIsDisplayed()
    }

    @Composable
    private fun SubtitlesNavigationHarness(
        navigation: DiscoveryNavigationViewModel,
        itemViewModel: ItemDetailViewModel,
        subtitleViewModel: SubtitleManagementViewModel
    ) {
        val state by navigation.uiState.collectAsStateWithLifecycle()
        when (val destination = state.current) {
            is DiscoveryDestination.ItemDetail -> ItemDetailRoute(
                itemId = destination.itemId,
                onBack = { navigation.back() },
                onSubtitles = { itemId, title ->
                    navigation.navigate(
                        DiscoveryDestination.SubtitleManagement(itemId, title)
                    )
                },
                viewModel = itemViewModel
            )
            is DiscoveryDestination.SubtitleManagement -> {
                val subtitleState by subtitleViewModel.uiState.collectAsStateWithLifecycle()
                Column {
                    SubtitleManagementScreen(
                        state = subtitleState,
                        onBack = { navigation.back() },
                        onRetryTracks = subtitleViewModel::retryTracks,
                        onSearch = subtitleViewModel::search,
                        onPreview = subtitleViewModel::preview,
                        onClosePreview = subtitleViewModel::closePreview,
                        onDownload = subtitleViewModel::download,
                        onRequestDelete = subtitleViewModel::requestDelete,
                        onCancelDelete = subtitleViewModel::cancelDelete,
                        onConfirmDelete = subtitleViewModel::confirmDelete
                    )
                }
            }
            else -> Box {}
        }
    }

    @Composable
    private fun PlaybackExtrasHarness(
        navigation: DiscoveryNavigationViewModel,
        playbackViewModel: PlaybackViewModel
    ) {
        val state by navigation.uiState.collectAsStateWithLifecycle()
        when (val destination = state.current) {
            is DiscoveryDestination.Playback -> {
                if (destination.itemId == "ep-1") {
                    PlaybackRoute(
                        itemId = destination.itemId,
                        title = destination.title,
                        onBack = { navigation.back() },
                        onManageSubtitles = { itemId, title ->
                            navigation.navigate(
                                DiscoveryDestination.SubtitleManagement(itemId, title)
                            )
                        },
                        onPlayNext = { itemId, title ->
                            navigation.replaceCurrent(
                                DiscoveryDestination.Playback(itemId, title)
                            )
                        },
                        viewModel = playbackViewModel
                    )
                } else {
                    androidx.compose.material3.Text(
                        text = "Playback: ${destination.title}",
                        modifier = Modifier
                    )
                }
            }
            is DiscoveryDestination.SubtitleManagement -> androidx.compose.material3.Text(
                text = context.getString(R.string.subtitles_title)
            )
            else -> Box {}
        }
    }
}
