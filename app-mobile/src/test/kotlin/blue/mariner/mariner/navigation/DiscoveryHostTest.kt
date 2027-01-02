package blue.mariner.mariner.navigation

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.SeasonDetailViewModel
import blue.mariner.mariner.discovery.sampleEpisode
import blue.mariner.mariner.discovery.sampleSeasonDetail
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.party.ManualPartySleeper
import blue.mariner.mariner.realtime.ViewerEventsShellViewModel
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryHostTest {
    @get:Rule
    val rule = createComposeRule()

    private val session = DiscoveryBreadthSessionFixture()
    private val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
    private val gateway = FakePartyGateway()
    private val events = ViewerEventsShellViewModel(
        session,
        gateway,
        ViewerInvalidationBus(),
        ManualPartySleeper()
    )

    @After
    fun close() {
        navigation.viewModelScope.cancel()
        events.viewModelScope.cancel()
    }

    @Test
    fun `playback returns to the scrolled second page with fresh progress each time`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val discovery = FakeDiscoveryGateway()
        var position = 10
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        discovery.seasonItemsHandler = { _, offset, limit ->
            requireNotNull(offset)
            requireNotNull(limit)
            val episodes = (offset + 1..minOf(offset + limit, 32)).map { number ->
                sampleEpisode("ep-$number", number).copy(
                    positionSeconds = if (number == 28) position.toDouble() else null,
                    durationSeconds = 100.0
                )
            }
            PaginatedMediaItems(items = episodes, total = 32)
        }
        val season = SeasonDetailViewModel(
            discovery,
            session,
            DiscoveryContentMapper(context),
            MarinerErrorMessages(context),
            context
        )
        rule.runOnIdle { navigation.navigate(DiscoveryDestination.SeasonDetail("season")) }
        rule.setContent {
            ShellTestTheme {
                DiscoveryHost(navigation, events) { state ->
                    val current = state.current
                    if (current is DiscoveryDestination.SeasonDetail) {
                        navigation.SeasonDestination(state, current, season)
                    }
                }
            }
        }
        val list = rule.onNodeWithTag("season-detail-scroll")
        list.performScrollToKey("season-detail-episodes-footer")
        rule.runOnIdle {
            assertEquals(listOf(0, 24), discovery.seasonItemRequests.map { it.second })
        }
        list.performScrollToNode(hasText("Episode 28"))
        val episode = rule.onNodeWithText("Episode 28")
        val top = episode.fetchSemanticsNode().boundsInRoot.top
        fun assertProgress() {
            val text = context.getString(R.string.home_progressPercentage, position)
            rule.onNodeWithText(text, substring = true).assertIsDisplayed()
        }
        assertProgress()
        for (next in listOf(40, 75)) {
            episode.performClick()
            rule.runOnIdle {
                val item = DiscoveryDestination.ItemDetail("ep-28")
                assertEquals(item, navigation.uiState.value.current)
                navigation.navigate(DiscoveryDestination.Playback("ep-28", "Episode 28"))
            }
            rule.runOnIdle {
                position = next
                navigation.back()
            }
            rule.runOnIdle { navigation.back() }
            assertEquals(top, episode.fetchSemanticsNode().boundsInRoot.top)
            assertProgress()
        }
        episode.performClick()
        rule.runOnIdle { navigation.back() }
        assertProgress()
        assertEquals(listOf(0, 24, 24, 24), discovery.seasonItemRequests.map { it.second })
        assertEquals(listOf("season"), discovery.seasonRequests)
        season.viewModelScope.cancel()
    }

    @Test
    fun `popping and reopening in one frame creates fresh content and keeps inactive state`() {
        val item = DiscoveryDestination.ItemDetail("same")
        var creations = 0
        var visible = 0
        val restoration = StateRestorationTester(rule)
        rule.runOnIdle { navigation.navigate(item) }
        restoration.setContent {
            ShellTestTheme {
                DiscoveryHost(navigation, events) {
                    val marker = rememberSaveable { ++creations }
                    SideEffect { visible = marker }
                }
            }
        }
        rule.runOnIdle {
            assertEquals(1, visible)
            navigation.selectTab(PrimaryDestination.Search)
            navigation.navigate(item)
        }
        rule.runOnIdle {
            assertEquals(2, visible)
            navigation.back()
            navigation.navigate(item)
        }
        rule.runOnIdle { assertEquals(3, visible) }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(3, visible)
            navigation.replaceCurrent(DiscoveryDestination.ItemDetail("other"))
            navigation.replaceCurrent(item)
        }
        rule.runOnIdle {
            assertEquals(4, visible)
            navigation.selectTab(PrimaryDestination.Home)
        }
        rule.runOnIdle { assertEquals(1, visible) }
    }

    @Test
    fun `viewer stream subscribes only while started and cancels on disposal`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val visible = mutableStateOf(true)
        val stream = MutableSharedFlow<SseStreamEvent>()
        gateway.viewerEventsHandler = { stream }
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        rule.setContent {
            ShellTestTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    if (visible.value) DiscoveryHost(navigation, events) {}
                }
            }
        }
        rule.runOnIdle {
            assertEquals(0, gateway.viewerEventLastIds.size)
            owner.lifecycle.currentState = Lifecycle.State.STARTED
        }
        rule.runOnIdle {
            assertEquals(1, stream.subscriptionCount.value)
            owner.lifecycle.currentState = Lifecycle.State.CREATED
        }
        rule.runOnIdle {
            assertEquals(0, stream.subscriptionCount.value)
            owner.lifecycle.currentState = Lifecycle.State.STARTED
        }
        rule.runOnIdle {
            assertEquals(2, gateway.viewerEventLastIds.size)
            visible.value = false
        }
        rule.runOnIdle { assertEquals(0, stream.subscriptionCount.value) }
    }

    @Test
    fun `only active tab composes and reset discards visible and retained saveable state`() {
        val restoration = StateRestorationTester(rule)
        val active = mutableMapOf<PrimaryDestination, String>()
        var creations = 0
        restoration.setContent {
            ShellTestTheme {
                DiscoveryHost(navigation, events) { state ->
                    val marker = rememberSaveable { "${state.selected}:${++creations}" }
                    DisposableEffect(state.selected, marker) {
                        active[state.selected] = marker
                        onDispose { active.remove(state.selected) }
                    }
                }
            }
        }
        fun expect(tab: PrimaryDestination, creation: Int) {
            rule.runOnIdle { assertEquals(mapOf(tab to "$tab:$creation"), active) }
        }
        expect(PrimaryDestination.Home, 1)
        rule.runOnIdle { navigation.selectTab(PrimaryDestination.Search) }
        expect(PrimaryDestination.Search, 2)
        rule.runOnIdle { navigation.selectTab(PrimaryDestination.Home) }
        expect(PrimaryDestination.Home, 1)
        rule.runOnIdle { session.relogin() }
        expect(PrimaryDestination.Home, 3)
        rule.runOnIdle { navigation.selectTab(PrimaryDestination.Search) }
        expect(PrimaryDestination.Search, 4)
        restoration.emulateSavedInstanceStateRestore()
        expect(PrimaryDestination.Search, 4)
        rule.runOnIdle { navigation.selectTab(PrimaryDestination.Home) }
        expect(PrimaryDestination.Home, 3)
    }
}
