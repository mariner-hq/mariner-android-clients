package blue.mariner.mariner.tv

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.session.DeviceSignInStatus
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.login.TvLoginRoute
import blue.mariner.mariner.tv.login.TvLoginViewModel
import blue.mariner.mariner.tv.session.TvDeviceChallenge
import java.time.Duration
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp")
class TvDeviceSignInScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `stop discards pending approval and foreground requires a fresh attempt`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val server = "https://tv.example.com"
        val gateway = FakeTvSessionGateway(initialSession = null)
        var starts = 0
        val polls = mutableListOf<Int>()
        gateway.deviceStartHandler = {
            val attempt = ++starts
            TvDeviceChallenge("ABCD-2345", "$server/connect", 300, 5) {
                polls += attempt
                if (polls.size == 1) DeviceSignInStatus.Pending else DeviceSignInStatus.SignedIn
            }
        }
        val vm = TvLoginViewModel(
            gateway,
            InMemoryServerAddressPreferences(server),
            context,
            TvErrorMessages(context)
        )
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                MarinerTheme { TvLoginRoute(viewModel = vm) }
            }
        }
        val looper = shadowOf(Looper.getMainLooper())
        compose.runOnIdle { vm.startDeviceSignIn() }
        looper.idleFor(Duration.ofSeconds(5))
        assertEquals(listOf(1), polls)
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        compose.runOnIdle { vm.startDeviceSignIn() }
        looper.idleFor(Duration.ofSeconds(10))
        assertEquals(listOf(1), polls)
        assertNull(vm.uiState.value.deviceSignIn)
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        looper.idleFor(Duration.ofSeconds(5))
        assertEquals(1, starts)
        compose.runOnIdle { vm.startDeviceSignIn() }
        looper.idleFor(Duration.ofSeconds(5))
        assertEquals(listOf(1, 2), polls)
        assertNull(vm.uiState.value.deviceSignIn)
    }

    @Test
    @Config(sdk = [37])
    fun `remote can start without credentials and Back restores username focus`() {
        val app = shadowOf(context as Application)
        app.denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).clearAllNetworks()
        val back = BackDispatcherFixture()
        val server = "http://192.168.1.5:8096"
        val url = "$server/connect"
        val gateway = FakeTvSessionGateway(initialSession = null)
        gateway.deviceStartHandler = {
            TvDeviceChallenge("ABCD-2345", url, 300, 5) { awaitCancellation() }
        }
        val vm = TvLoginViewModel(
            gateway,
            InMemoryServerAddressPreferences(server),
            context,
            TvErrorMessages(context)
        )
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back) {
                MarinerTheme { TvLoginRoute(viewModel = vm) }
            }
        }
        val fields = compose.loginFields(2)
        fields[0].assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        fields[1].assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText(context.getString(R.string.tvLogin_useCode))
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        val rationale = context.getString(R.string.localNetwork_rationale)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(rationale)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(rationale).assertIsDisplayed()
        assertNull(vm.uiState.value.deviceSignIn)
        compose.onNodeWithText(context.getString(R.string.localNetwork_cancel)).performClick()
        app.grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        compose.onNodeWithText(context.getString(R.string.tvLogin_useCode))
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.loginFields(0)
        compose.onNodeWithText(url).assertIsDisplayed()
        compose.onNodeWithText("ABCD-2345").assertIsDisplayed()
        compose.onNodeWithContentDescription(
            context.getString(R.string.tvLogin_spokenCode, "A B C D - 2 3 4 5")
        ).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.tvLogin_usePassword))
            .assertIsFocused()
        compose.runOnIdle { back.pressBack() }
        compose.loginFields(2)[0].assertIsFocused()
        assertNull(vm.uiState.value.deviceSignIn)
    }
}
