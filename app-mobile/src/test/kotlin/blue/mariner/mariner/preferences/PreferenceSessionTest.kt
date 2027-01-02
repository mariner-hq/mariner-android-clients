@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package blue.mariner.mariner.preferences

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.onboarding.OnboardingShellViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PreferenceSessionTest : PreferencesRepositoryFixture(StandardTestDispatcher()) {
    private val model = lazy { OnboardingShellViewModel(session, gateway) }
    private val tour by model

    @After
    fun cancel() {
        if (model.isInitialized()) tour.viewModelScope.cancel()
    }

    @Test
    fun `only confirmed thresholds apply and a replacement login cannot inherit them`() = runTest {
        val key = PreferenceKeys.COMPLETION_PERCENT
        gateway.preferencesHandler = {
            PreferencesResponse(listOf(preference(key, JsonPrimitive(99), kind = "int")))
        }
        gateway.setPreferenceHandler = { name, value ->
            PreferenceAppliedResponse(name, value, "profile", true)
        }
        repo.onForeground()
        runCurrent()
        val viewer = requireNotNull(session.currentSignOutFence())
        repo.submit(key, JsonPrimitive(75))
        assertEquals(JsonPrimitive(75), repo.state.value.displayedPreferences.single().value)
        assertEquals(99, repo.forViewer(viewer).profile.completionPercent)
        runCurrent()
        assertEquals(75, repo.forViewer(viewer).profile.completionPercent)
        repo.onBackground()
        session.relogin()
        assertEquals(PlaybackPreferences(), repo.forViewer(session.currentSignOutFence()))
        assertEquals(PlaybackPreferences(), repo.forViewer(viewer))
    }

    @Test
    fun `signed-out foreground waits for sign-in and avoids duplicate initialization`() = runTest {
        session.sessionState.value = null
        repo.onForeground()
        tour.onForeground()
        repo.submit("interface.language", JsonPrimitive("fr"))
        repo.reset("playback.default_volume")
        runCurrent()
        assertEquals(0, gateway.preferencesCalls)
        assertTrue(gateway.setPreferenceCalls.isEmpty())
        assertTrue(gateway.resetPreferenceCalls.isEmpty())
        session.sessionState.value = testSession()
        repo.onForeground()
        tour.onForeground()
        runCurrent()
        assertEquals(2, gateway.preferencesCalls)
        repo.onForeground()
        tour.onForeground()
        runCurrent()
        assertEquals(2, gateway.preferencesCalls)
    }

    @Test
    fun `background relogin clears playback and ignores a late refresh`() = runTest {
        serveVolume()
        repo.onForeground()
        runCurrent()
        assertEquals(50, repo.playbackPreferences.value.defaultVolume)
        val gate = CompletableDeferred<Unit>()
        gateway.preferencesHandler = {
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        repo.refresh()
        runCurrent()
        assertEquals(2, gateway.preferencesCalls)
        repo.onBackground()
        session.relogin()
        gate.complete(Unit)
        runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(PlaybackPreferences(), repo.playbackPreferences.value)
        assertEquals(PreferencesState(), repo.state.value)
        serveVolume()
        repo.onForeground()
        runCurrent()
        assertEquals(3, gateway.preferencesCalls)
    }

    @Test
    fun `same-user login before initial dispatch only loads the replacement session`() = runTest {
        repo.onForeground()
        tour.onForeground()
        session.relogin()
        runCurrent()
        assertEquals(2, gateway.preferencesCalls)
        assertTrue(repo.state.value.loaded)
        assertTrue(tour.uiState.value.showTour)
        session.relogin()
        runCurrent()
        assertEquals(4, gateway.preferencesCalls)
    }

    @Test
    fun `queued tour completion cannot run against a replacement account`() = runTest {
        tour.onForeground()
        runCurrent()
        tour.completeTour()
        assertTrue(tour.uiState.value.isSaving)
        session.sessionState.value = testSession(userId = "other")
        runCurrent()
        assertTrue(gateway.setPreferenceCalls.isEmpty())
        assertTrue(tour.uiState.value.showTour)
    }

    @Test
    fun `same-user login rejects late tour expiry and reloads the tour`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { _, _ ->
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        tour.onForeground()
        runCurrent()
        tour.completeTour()
        runCurrent()
        assertEquals(1, gateway.setPreferenceCalls.size)
        gate.complete(Unit)
        session.relogin()
        runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(2, gateway.preferencesCalls)
        assertTrue(tour.uiState.value.showTour)
    }

    @Test
    fun `same-user login drops the trailing preference write before the observer runs`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            withContext(NonCancellable) { gate.await() }
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        repo.onForeground()
        runCurrent()
        repo.submit("interface.language", JsonPrimitive("fr"))
        runCurrent()
        repo.submit("interface.language", JsonPrimitive("de"))
        gate.complete(Unit)
        session.relogin()
        runCurrent()
        assertEquals(1, gateway.setPreferenceCalls.size)
        assertEquals(2, gateway.preferencesCalls)
        assertTrue(repo.state.value.savingKeys.isEmpty())
        assertTrue(repo.state.value.optimisticValues.isEmpty())
    }

    @Test
    fun `same-account sign-in survives delayed expiry from reset reload`() = runTest {
        val gate = CompletableDeferred<Unit>()
        session.expiryGate = gate
        val original = checkNotNull(session.currentSignOutFence())
        serveVolume()
        repo.onForeground()
        runCurrent()
        gateway.resetPreferenceHandler = { key ->
            PreferenceAppliedResponse(key, JsonPrimitive(20), "default", true)
        }
        gateway.preferencesHandler = { throw MarinerError.Unauthorized() }
        repo.reset("playback.default_volume")
        runCurrent()
        assertEquals(2, gateway.preferencesCalls)
        assertEquals(1, session.expiryAttempts.size)
        assertTrue(repo.state.value.authExpired)

        serveVolume()
        session.relogin()
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(listOf(original), session.expiryAttempts)
        assertNull(session.notice.value)
        assertEquals(50, repo.playbackPreferences.value.defaultVolume)
        assertTrue(repo.state.value.loaded)
        assertFalse(repo.state.value.authExpired)
        assertTrue(repo.state.value.savingKeys.isEmpty())
    }

    @Test
    fun `late reset cannot reload the next generation`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.resetPreferenceHandler = { key ->
            withContext(NonCancellable) { gate.await() }
            PreferenceAppliedResponse(key, JsonPrimitive("en"), "default", true)
        }
        repo.onForeground()
        runCurrent()
        repo.reset("interface.language")
        runCurrent()
        assertEquals(1, gateway.resetPreferenceCalls.size)
        repo.onBackground()
        gate.complete(Unit)
        session.relogin()
        runCurrent()
        assertEquals(1, gateway.preferencesCalls)
        assertEquals(PreferencesState(), repo.state.value)
    }
}
