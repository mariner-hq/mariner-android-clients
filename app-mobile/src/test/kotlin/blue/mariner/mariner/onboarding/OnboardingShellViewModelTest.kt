package blue.mariner.mariner.onboarding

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
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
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

    @Test
    fun `loading does not flash tour and first run shows when preference is false`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = {
            gate.await()
            preferencesResponse(false)
        }
        val session = AccountFakeSessionGateway()
        val viewModel = OnboardingShellViewModel(session, gateway)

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
    fun `completed preference suppresses the automatic tour and missing key is first run`() =
        runTest {
            val gateway = FakeAccountGateway()
            gateway.preferencesHandler = { preferencesResponse(true) }
            val session = AccountFakeSessionGateway()
            val viewModel = OnboardingShellViewModel(session, gateway)

            viewModel.onForeground()

            val completed = viewModel.uiState.awaitState { it.loaded }
            assertFalse(completed.showTour)
            assertFalse(completed.autoShowTour)

            val missingGateway = FakeAccountGateway()
            missingGateway.preferencesHandler = { PreferencesResponse(emptyList()) }
            val missing = OnboardingShellViewModel(AccountFakeSessionGateway(), missingGateway)
            missing.onForeground()
            assertTrue(missing.uiState.awaitState { it.loaded && it.showTour }.autoShowTour)
        }

    @Test
    fun `preference read failure skips auto show and manual replay still works without writes`() =
        runTest {
            val failures = listOf(
                MarinerError.Network(IOException("offline")),
                MarinerError.Server(500, "server failure"),
                MarinerError.Decoding(IllegalArgumentException("bad json"))
            )
            failures.forEach { error ->
                val gateway = FakeAccountGateway()
                gateway.preferencesHandler = { throw error }
                val viewModel = OnboardingShellViewModel(AccountFakeSessionGateway(), gateway)

                viewModel.onForeground()
                val failed = viewModel.uiState.awaitState { it.loaded }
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
            }
        }

    @Test
    fun `skip and done save preference and close only after server confirms`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = { preferencesResponse(false) }
        val saveGate = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            saveGate.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        val session = AccountFakeSessionGateway()
        val viewModel = OnboardingShellViewModel(session, gateway)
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
            val gateway = FakeAccountGateway()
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
            val viewModel = OnboardingShellViewModel(AccountFakeSessionGateway(), gateway)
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
    fun `401 during load or save routes session expiry once`() = runTest {
        val loadGateway = FakeAccountGateway()
        loadGateway.preferencesHandler = { throw MarinerError.Unauthorized() }
        val loadSession = AccountFakeSessionGateway()
        val loadViewModel = OnboardingShellViewModel(loadSession, loadGateway)
        loadViewModel.onForeground()
        loadViewModel.uiState.awaitState {
            loadSession.unauthorizedCalls == 1 && it == OnboardingUiState()
        }
        assertEquals(1, loadSession.unauthorizedCalls)
        assertFalse(loadViewModel.uiState.value.showTour)

        val saveGateway = FakeAccountGateway()
        saveGateway.preferencesHandler = { preferencesResponse(false) }
        saveGateway.setPreferenceHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val saveSession = AccountFakeSessionGateway()
        val saveViewModel = OnboardingShellViewModel(saveSession, saveGateway)
        saveViewModel.onForeground()
        saveViewModel.uiState.awaitState { it.loaded && it.showTour }
        saveViewModel.completeTour()
        saveViewModel.uiState.awaitState {
            saveSession.unauthorizedCalls == 1 && it == OnboardingUiState()
        }
        assertEquals(1, saveSession.unauthorizedCalls)
        assertFalse(saveViewModel.uiState.value.showTour)
    }

    @Test
    fun `account switch and sign out reset onboarding state and fence stale loads`() = runTest {
        val gateway = FakeAccountGateway()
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
        val session = AccountFakeSessionGateway()
        val viewModel = OnboardingShellViewModel(session, gateway)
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
            val gateway = FakeAccountGateway()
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
            val session = AccountFakeSessionGateway()
            val viewModel = OnboardingShellViewModel(session, gateway)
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
