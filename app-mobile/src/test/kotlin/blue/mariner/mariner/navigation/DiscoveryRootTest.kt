package blue.mariner.mariner.navigation

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.shell.ProductionShellFixture
import kotlinx.coroutines.cancel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
internal class DiscoveryRootTest : ProductionShellFixture() {
    @Test
    fun `restoring Search defers shared feed creation until Library is opened`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitServerRequest("/api/v1/home")
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        val handle = SavedStateHandle(
            mapOf("discovery_selected_tab" to PrimaryDestination.Search.key)
        )
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
        fun hasHomeScope(): Boolean {
            val saved = SavedStateHandle.createHandle(handle.savedStateProvider().saveState(), null)
            val scopes = checkNotNull(saved.get<Bundle>("discovery_destination_states"))
            return scopes.containsKey(SHARED_HOME_SCOPE_KEY)
        }
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MarinerTheme {
                        DiscoveryRoot(onSignOut = { false }, navigationViewModel = navigation)
                    }
                }
            }
            composeRule.onNodeWithTag("nav-tab-Search").assertIsSelected()
            composeRule.runOnIdle { assertFalse(hasHomeScope()) }
            assertSingleRequest("/api/v1/home")
            openLibrary()
            composeRule.runOnIdle { assertTrue(hasHomeScope()) }
        } finally {
            scenario.close()
            navigation.reset()
            navigation.viewModelScope.cancel()
        }
    }
}
