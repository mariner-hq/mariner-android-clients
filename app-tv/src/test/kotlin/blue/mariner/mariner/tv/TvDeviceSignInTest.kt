package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.DeviceSignInStatus
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.login.TvDeviceSignInState
import blue.mariner.mariner.tv.login.TvLoginViewModel
import blue.mariner.mariner.tv.session.TvDeviceChallenge
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TvDeviceSignInTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val gateway = FakeTvSessionGateway(initialSession = null)
    private val server = "http://192.168.1.5:8096"
    private val code = "ABCD-2JKL"
    private val url = "$server/connect"

    private fun login() = TvLoginViewModel(
        gateway,
        InMemoryServerAddressPreferences(server),
        context,
        TvErrorMessages(context)
    ).apply { onLoginStarted() }

    @Test
    fun `late approval after stop cannot clear a new attempt and Back ends polling`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var polls = 0
        gateway.deviceStartHandler = {
            TvDeviceChallenge(code, url, 90, 5) {
                polls++
                withContext(NonCancellable) { gate.await() }
                DeviceSignInStatus.SignedIn
            }
        }
        val vm = login()
        vm.onUsernameChange("viewer")
        vm.startDeviceSignIn()
        testScheduler.advanceTimeBy(5001)
        assertEquals(1, polls)
        vm.onLoginStopped()
        assertNull(vm.uiState.value.deviceSignIn)
        vm.onLoginStarted()
        vm.startDeviceSignIn()
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals("viewer", vm.uiState.value.username)
        assertEquals(TvDeviceSignInState.Waiting(code, url), vm.uiState.value.deviceSignIn)
        vm.cancelDeviceSignIn()
        testScheduler.advanceUntilIdle()
        assertEquals(1, polls)
        assertNull(vm.uiState.value.deviceSignIn)
    }

    @Test
    fun `waits for interval and backs off on throttling and transient failures`() = runTest {
        val polls = mutableListOf<Long>()
        var starts = 0
        gateway.deviceStartHandler = {
            assertEquals(server, it)
            starts++
            TvDeviceChallenge(code, url, 90, 5) {
                polls += testScheduler.currentTime
                when (polls.size) {
                    1 -> DeviceSignInStatus.Pending
                    2 -> DeviceSignInStatus.Throttled(12)
                    3 -> throw MarinerError.Network(IOException("offline"))
                    4 -> throw MarinerError.Server(503, retryAfterSeconds = 15)
                    5 -> DeviceSignInStatus.Throttled(1)
                    else -> DeviceSignInStatus.SignedIn
                }
            }
        }
        val vm = login()
        vm.onUsernameChange("viewer")
        vm.onPasswordChange("secret")
        vm.startDeviceSignIn()
        vm.startDeviceSignIn()
        vm.submit()
        val state = vm.uiState.value
        assertEquals("", state.password)
        assertTrue(state.isCleartextRemote)
        assertFalse(state.toString().contains(code))
        assertFalse(state.deviceSignIn.toString().contains(url))
        assertEquals(TvDeviceSignInState.Waiting(code, url), state.deviceSignIn)
        assertTrue(gateway.signInCalls.isEmpty())
        assertEquals(1, starts)
        testScheduler.advanceTimeBy(10_001)
        assertEquals(TvDeviceSignInState.Waiting(code, url, true), vm.uiState.value.deviceSignIn)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(5000L, 10000L, 22000L, 32000L, 47000L, 52000L), polls)
        assertNull(vm.uiState.value.deviceSignIn)
        assertEquals("", vm.uiState.value.username)
    }

    @Test
    fun `expiry cancels an outstanding request and denial removes the code`() = runTest {
        var cancelled = false
        gateway.deviceStartHandler = {
            TvDeviceChallenge(code, url, 8, 5) {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }
        }
        val vm = login()
        vm.startDeviceSignIn()
        testScheduler.advanceUntilIdle()
        assertTrue(cancelled)
        assertEquals(8000L, testScheduler.currentTime)
        val failed = TvDeviceSignInState.Failed(context.getString(R.string.tvLogin_codeExpired))
        assertEquals(failed, vm.uiState.value.deviceSignIn)
        vm.cancelDeviceSignIn()
        gateway.deviceStartHandler = {
            TvDeviceChallenge(code, url, 90, 5) { DeviceSignInStatus.DeniedOrExpired }
        }
        vm.startDeviceSignIn()
        testScheduler.advanceUntilIdle()
        assertEquals(failed, vm.uiState.value.deviceSignIn)
        assertEquals(13000L, testScheduler.currentTime)
    }

    @Test
    fun `Back cancels start and editing the server stops polling`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val challenge = TvDeviceChallenge(code, url, 60, 5) { error("Unexpected poll") }
        gateway.deviceStartHandler = {
            gate.await()
            challenge
        }
        val vm = login()
        vm.startDeviceSignIn()
        assertEquals(TvDeviceSignInState.Starting, vm.uiState.value.deviceSignIn)
        vm.cancelDeviceSignIn()
        gate.complete(Unit)
        assertNull(vm.uiState.value.deviceSignIn)
        vm.startDeviceSignIn()
        vm.onServerAddressChange("https://other.example.com")
        testScheduler.advanceUntilIdle()
        assertNull(vm.uiState.value.deviceSignIn)
        assertFalse(vm.uiState.value.isCleartextRemote)
    }

    @Test
    fun `superseded starts and stale polls release the form without an error`() = runTest {
        val vm = login()
        gateway.deviceStartHandler = { throw CancellationException("Superseded") }
        vm.startDeviceSignIn()
        assertNull(vm.uiState.value.deviceSignIn)
        gateway.deviceStartHandler = {
            TvDeviceChallenge(code, url, 90, 5) { DeviceSignInStatus.Stale }
        }
        vm.startDeviceSignIn()
        testScheduler.advanceUntilIdle()
        assertNull(vm.uiState.value.deviceSignIn)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(5000L, testScheduler.currentTime)
    }

    @Test
    fun `older server keeps password sign in available without showing protocol errors`() =
        runTest {
            gateway.deviceStartHandler = { throw MarinerError.Server(404, "raw") }
            val vm = login()
            vm.startDeviceSignIn()
            assertEquals(
                TvDeviceSignInState.Failed(context.getString(R.string.tvLogin_codeUnavailable)),
                vm.uiState.value.deviceSignIn
            )
            vm.cancelDeviceSignIn()
            vm.onUsernameChange("viewer")
            vm.onPasswordChange("secret")
            vm.submit()
            assertEquals(server, gateway.signInCalls.single().serverAddress)
        }
}
