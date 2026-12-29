package blue.mariner.mariner.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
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
