package blue.mariner.mariner.onboarding

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.account.AccountFakeSessionGateway
import blue.mariner.mariner.account.FakeAccountGateway
import blue.mariner.mariner.account.accountSession
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnboardingShellViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val session = AccountFakeSessionGateway()
    private val gateway = FakeAccountGateway()
    private val viewModel by lazy { OnboardingShellViewModel(session, gateway) }

    @After
    fun tearDown() = viewModel.viewModelScope.cancel()

    @Test
    fun `loading does not flash tour and first run shows when preference is false`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.preferencesHandler = {
            gate.await()
            preferencesResponse(false)
        }

        viewModel.onForeground()
        assertFalse(viewModel.uiState.value.loaded)
        assertFalse(viewModel.uiState.value.showTour)
        assertEquals(1, gateway.preferencesCalls)

        gate.complete(Unit)
        val state = viewModel.uiState.awaitState { it.loaded && it.showTour }
        assertTrue(state.loaded)
        assertTrue(state.autoShowTour)
        assertFalse(state.manualTour)
        assertFalse(state.isSaving)
        assertFalse(state.saveFailed)
    }

    @Test
    fun `completed preference suppresses the automatic tour`() = runTest {
        gateway.preferencesHandler = { preferencesResponse(true) }

        viewModel.onForeground()

        val completed = viewModel.uiState.awaitState { it.loaded }
        assertFalse(completed.showTour)
        assertFalse(completed.autoShowTour)
    }

    @Test
    fun `missing completion preference shows the first run tour`() = runTest {
        gateway.preferencesHandler = { PreferencesResponse(emptyList()) }
        viewModel.onForeground()
        assertTrue(viewModel.uiState.awaitState { it.loaded && it.showTour }.autoShowTour)
    }

    @Test
    fun `preference read failure skips auto show and manual replay still works without writes`() =
        runTest {
            val failures = listOf(
                MarinerError.Network(IOException("offline")),
                MarinerError.Server(500, "server failure"),
                MarinerError.Decoding(IllegalArgumentException("bad json"))
            )
            failures.forEachIndexed { index, error ->
                gateway.preferencesHandler = { throw error }
                viewModel.onForeground()
                val failed = viewModel.uiState.awaitState { it.loaded }
                assertEquals(index + 1, gateway.preferencesCalls)
                assertFalse(failed.autoShowTour)
                assertFalse(failed.showTour)

                viewModel.replayTour()
                assertTrue(viewModel.uiState.value.showTour)
                assertTrue(viewModel.uiState.value.manualTour)
                viewModel.completeTour()
                val closed = viewModel.uiState.value
                assertFalse(closed.showTour)
                assertFalse(closed.manualTour)
                assertTrue(gateway.setPreferenceCalls.isEmpty())
                viewModel.onBackground()
            }
            gateway.preferencesHandler = { preferencesResponse(false) }
            viewModel.onForeground()
            assertTrue(viewModel.uiState.value.autoShowTour)
            assertEquals(failures.size + 1, gateway.preferencesCalls)
        }

    @Test
    fun `skip and done save preference and close only after server confirms`() = runTest {
        gateway.preferencesHandler = { preferencesResponse(false) }
        val saveGate = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            saveGate.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        viewModel.onForeground()
        viewModel.uiState.awaitState { it.loaded && it.showTour }

        viewModel.completeTour()
        assertTrue(viewModel.uiState.value.isSaving)
        assertTrue(viewModel.uiState.value.showTour)
        viewModel.completeTour()
        viewModel.retrySave()
        assertEquals(1, gateway.setPreferenceCalls.size)
        assertTrue(viewModel.uiState.value.showTour)

        saveGate.complete(Unit)
        val closed = viewModel.uiState.awaitState { !it.showTour && !it.isSaving }
        assertFalse(closed.autoShowTour)
        assertFalse(closed.saveFailed)
        val (key, value) = gateway.setPreferenceCalls.single()
        assertEquals("onboarding.tour_completed", key)
        assertTrue((value as JsonPrimitive).boolean)
        assertEquals("Alex", session.session.value?.displayName)
    }

    @Test
    fun `failed save stays retryable until confirmation and applied false does not close`() =
        runTest {
            gateway.preferencesHandler = { preferencesResponse(false) }
            var calls = 0
            gateway.setPreferenceHandler = { key, value ->
                calls += 1
                when (calls) {
                    1 -> PreferenceAppliedResponse(key, value, "profile", applied = false)
                    2 -> throw MarinerError.Server(500, "server busy")
                    else -> PreferenceAppliedResponse(key, value, "profile", applied = true)
                }
            }
            viewModel.onForeground()
            viewModel.uiState.awaitState { it.loaded && it.showTour }

            viewModel.completeTour()
            val notApplied = viewModel.uiState.awaitState {
                !it.isSaving && it.saveFailed
            }
            assertTrue(notApplied.showTour)
            assertTrue(notApplied.autoShowTour)

            viewModel.retrySave()
            val failed = viewModel.uiState.awaitState {
                !it.isSaving && it.saveFailed && gateway.setPreferenceCalls.size == 2
            }
            assertTrue(failed.showTour)

            viewModel.retrySave()
            val closed = viewModel.uiState.awaitState { !it.showTour && !it.isSaving }
            assertFalse(closed.saveFailed)
            assertEquals(3, gateway.setPreferenceCalls.size)
        }

    @Test
    fun `401 during load routes session expiry once`() = runTest {
        gateway.preferencesHandler = { throw MarinerError.Unauthorized() }
        viewModel.onForeground()
        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == OnboardingUiState()
        }
        assertEquals(1, session.unauthorizedCalls)
        assertFalse(viewModel.uiState.value.showTour)
    }

    @Test
    fun `401 during save routes session expiry once`() = runTest {
        gateway.preferencesHandler = { preferencesResponse(false) }
        gateway.setPreferenceHandler = { _, _ -> throw MarinerError.Unauthorized() }
        viewModel.onForeground()
        viewModel.uiState.awaitState { it.loaded && it.showTour }
        viewModel.completeTour()
        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == OnboardingUiState()
        }
        assertEquals(1, session.unauthorizedCalls)
        assertFalse(viewModel.uiState.value.showTour)
    }

    @Test
    fun `account switch and sign out reset onboarding state and fence stale loads`() = runTest {
        var calls = 0
        val firstGate = CompletableDeferred<Unit>()
        gateway.preferencesHandler = {
            calls += 1
            if (calls == 1) {
                firstGate.await()
                preferencesResponse(false)
            } else {
                preferencesResponse(true)
            }
        }
        viewModel.onForeground()
        assertEquals(1, gateway.preferencesCalls)
        assertFalse(viewModel.uiState.value.showTour)

        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            displayName = "Other",
            profileId = "profile-2"
        )
        val switched = viewModel.uiState.awaitState { it.loaded }
        assertFalse(switched.showTour)
        assertEquals(2, gateway.preferencesCalls)
        firstGate.complete(Unit)
        assertFalse(viewModel.uiState.value.showTour)

        session.sessionState.value = null
        assertEquals(OnboardingUiState(), viewModel.uiState.value)
        assertFalse(viewModel.uiState.value.showTour)
        viewModel.replayTour()

        session.sessionState.value = accountSession(
            userId = "user-3",
            username = "new",
            displayName = "New",
            profileId = "profile-3"
        )
        val signedIn = viewModel.uiState.awaitState { it.loaded }
        assertFalse(signedIn.showTour)
        assertEquals(3, gateway.preferencesCalls)
    }

    @Test
    fun `account switch during save cancels stale completion and leaves new account retryable`() =
        runTest {
            var loads = 0
            gateway.preferencesHandler = {
                loads += 1
                preferencesResponse(loads > 1)
            }
            val saveGate = CompletableDeferred<Unit>()
            gateway.setPreferenceHandler = { key, value ->
                saveGate.await()
                PreferenceAppliedResponse(key, value, "profile", true)
            }
            viewModel.onForeground()
            viewModel.uiState.awaitState { it.loaded && it.showTour }

            viewModel.completeTour()
            assertTrue(viewModel.uiState.value.isSaving)
            session.sessionState.value = accountSession(
                userId = "user-2",
                username = "other",
                displayName = "Other",
                profileId = "profile-2"
            )
            val switched = viewModel.uiState.awaitState { it.loaded }
            assertFalse(switched.isSaving)
            assertFalse(switched.showTour)

            saveGate.complete(Unit)
            assertFalse(viewModel.uiState.value.showTour)
            assertEquals(1, gateway.setPreferenceCalls.size)
        }

    private fun preferencesResponse(completed: Boolean): PreferencesResponse = PreferencesResponse(
        listOf(
            PreferenceValueResponse(
                key = "onboarding.tour_completed",
                value = JsonPrimitive(completed),
                source = if (completed) "profile" else "default",
                kind = "bool",
                section = "onboarding",
                options = emptyList(),
                hidden = true
            )
        )
    )
}
