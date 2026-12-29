package blue.mariner.mariner.account

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class AccountViewModelTest : AccountViewModelFixture() {
    @Test
    fun `loads profile stats devices and sessions independently when one fails`() {
        gateway.statsHandler = { throw MarinerError.Server(500, "raw") }
        gateway.devicesHandler = { listOf(sampleDevice(id = "device-1", name = "Phone")) }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1", isCurrent = true)) }

        val state = settle()
        assertTrue(state.devicesLoaded && state.sessionsLoaded)
        assertFalse(state.statsLoading)
        assertEquals("Alex", state.profile?.displayName)
        assertNull(state.stats)
        assertEquals(context.getString(R.string.account_statsLoadError), state.statsError)
        assertEquals(listOf("Phone"), state.devices.map { it.displayName })
        assertEquals(listOf("session-1"), state.sessions.map { it.id })
        assertNull(state.devicesError)
        assertNull(state.sessionsError)
        assertEquals(1, gateway.statsCalls)
        assertEquals(1, gateway.devicesCalls)
        assertEquals(1, gateway.sessionsCalls)
    }

    @Test
    fun `stats refresh preserves loaded data on failure and retry recovers`() {
        gateway.statsHandler = {
            when (gateway.statsCalls) {
                1 -> sampleStats(watchedSeconds = 5400L, completed = 2L)
                2 -> throw MarinerError.Network(IOException("offline"))
                else -> sampleStats(watchedSeconds = 7200L, completed = 5L)
            }
        }
        val initial = settle().stats
        assertEquals("1.5 h", initial?.watchedTime)

        viewModel.retryStats()
        val failed = settle()
        assertFalse(failed.statsLoading)
        assertEquals("1.5 h", failed.stats?.watchedTime)
        assertEquals(context.getString(R.string.errors_offline), failed.statsError)

        viewModel.retryStats()
        val recovered = settle()
        assertFalse(recovered.statsLoading)
        assertNull(recovered.statsError)
        assertEquals("2 h", recovered.stats?.watchedTime)
        assertEquals("5", recovered.stats?.completedItems)
        assertEquals(3, gateway.statsCalls)
    }

    @Test
    fun `simultaneous section 401 routes expiry once`() {
        gateway.statsHandler = { throw MarinerError.Unauthorized() }
        gateway.devicesHandler = { throw MarinerError.Unauthorized() }
        gateway.sessionsHandler = { throw MarinerError.Unauthorized() }

        assertExpired()
        assertNull(viewModel.uiState.value.statsError)
        assertNull(viewModel.uiState.value.devicesError)
        assertNull(viewModel.uiState.value.sessionsError)
    }

    @Test
    fun `same-account sign-in while expiry waits for the store survives`() {
        val gate = CompletableDeferred<Unit>()
        sessions.expiryGate = gate
        val original = checkNotNull(sessions.currentSignOutFence())
        gateway.statsHandler = { throw MarinerError.Unauthorized() }
        gateway.devicesHandler = { throw MarinerError.Unauthorized() }
        settle()
        assertEquals(1, sessions.expiryAttempts.size)

        gateway.statsHandler = { sampleStats() }
        gateway.devicesHandler = { emptyList() }
        sessions.relogin()
        settle()
        gate.complete(Unit)
        val fresh = settle()
        assertEquals(0, session.unauthorizedCalls)
        assertNull(session.notice.value)
        assertEquals(listOf(original), sessions.expiryAttempts)
        assertEquals(2L, fresh.signOutFence?.generation)
        assertEquals("Alex", fresh.profile?.displayName)

        gateway.statsHandler = { throw MarinerError.Unauthorized() }
        viewModel.retryStats()
        assertExpired()
        assertEquals(fresh.signOutFence, sessions.expiryAttempts.last())
    }

    @Test
    fun `account switch resets forms cancels stale reads and ignores stale mutations`() {
        val staleStatsGate = CompletableDeferred<Unit>()
        gateway.statsHandler = {
            if (gateway.statsCalls == 1) {
                withContext(NonCancellable) { staleStatsGate.await() }
                sampleStats(watchedSeconds = 3600L)
            } else {
                sampleStats(watchedSeconds = 7200L)
            }
        }
        val renameGate = CompletableDeferred<Unit>()
        gateway.renameHandler = { _, _ ->
            renameGate.await()
        }
        viewModel.onDisplayNameChange("Typing")
        viewModel.onCurrentPasswordChange("secret")
        viewModel.onNewPasswordChange("newsecret")
        // Start a mutation before switching accounts so its late reload is fenced.
        assertTrue(settle().devicesLoaded)
        viewModel.renameDevice("device-old", "Old")
        assertEquals(setOf("device-old"), settle().busyDeviceIds)
        assertEquals(1, gateway.renamedDevices.size)

        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            displayName = "Other",
            profileId = "profile-2",
            avatarKey = null
        )
        val switched = settle()
        assertFalse(switched.statsLoading)
        assertEquals("2 h", switched.stats?.watchedTime)
        assertEquals("Other", switched.editDisplayName)
        assertEquals(AccountPasswordForm(), switched.password)
        assertTrue(switched.busyDeviceIds.isEmpty())
        assertNull(switched.profileError)
        assertNull(switched.profileNotice)
        staleStatsGate.complete(Unit)
        renameGate.complete(Unit)
        settle()
        assertEquals("2 h", viewModel.uiState.value.stats?.watchedTime)
        assertEquals("Other", viewModel.uiState.value.profile?.displayName)
        assertEquals(2, gateway.devicesCalls)
    }

    @Test
    fun `same user re-login drops queued writes and ignores late expiry`() {
        val gate = CompletableDeferred<Unit>()
        gateway.renameHandler = { _, _ ->
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        settle()
        viewModel.renameDevice("device-1", "Old")
        assertEquals(setOf("device-1"), settle().busyDeviceIds)
        assertEquals(1, gateway.renamedDevices.size)

        viewModel.onCurrentPasswordChange("old")
        viewModel.onNewPasswordChange("newpassword")
        viewModel.changePassword()
        generation.value = 2L
        val fresh = settle()
        assertEquals(2L, fresh.signOutFence?.generation)
        assertEquals(AccountPasswordForm(), fresh.password)
        assertTrue(fresh.busyDeviceIds.isEmpty())
        assertTrue(gateway.passwordCalls.isEmpty())

        gate.complete(Unit)
        assertEquals(fresh, settle())
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `devices invalidation refreshes loaded sections only while visible and foreground`() {
        gateway.devicesHandler = { listOf(sampleDevice(id = "device-1")) }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1")) }
        settle()
        assertEquals(1, gateway.devicesCalls)
        assertEquals(1, gateway.sessionsCalls)
        assertEquals(1, gateway.statsCalls)

        viewModel.onVisible()
        viewModel.onForeground()
        settle()
        val devicesAfterForeground = gateway.devicesCalls
        val sessionsAfterForeground = gateway.sessionsCalls
        val statsAfterForeground = gateway.statsCalls

        invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
        settle()
        assertEquals(devicesAfterForeground + 1, gateway.devicesCalls)
        assertEquals(sessionsAfterForeground + 1, gateway.sessionsCalls)
        assertEquals(statsAfterForeground, gateway.statsCalls)

        viewModel.onHidden()
        invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
        settle()
        assertEquals(devicesAfterForeground + 1, gateway.devicesCalls)
        assertEquals(sessionsAfterForeground + 1, gateway.sessionsCalls)

        viewModel.onVisible()
        viewModel.onBackground()
        invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
        settle()
        assertEquals(devicesAfterForeground + 1, gateway.devicesCalls)
        assertEquals(sessionsAfterForeground + 1, gateway.sessionsCalls)
    }

    @Test
    fun `devices invalidation ignores unloaded lists`() {
        gateway.devicesHandler = { throw MarinerError.Server(500, "down") }
        gateway.sessionsHandler = { throw MarinerError.Server(500, "down") }
        settle()
        viewModel.onVisible()
        viewModel.onForeground()
        settle()
        val deviceCalls = gateway.devicesCalls
        val sessionCalls = gateway.sessionsCalls

        invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
        settle()

        assertEquals(deviceCalls, gateway.devicesCalls)
        assertEquals(sessionCalls, gateway.sessionsCalls)
        assertFalse(viewModel.uiState.value.devicesLoaded)
        assertFalse(viewModel.uiState.value.sessionsLoaded)
    }

    @Test
    fun `device activity label updates while the screen stays open past ninety seconds`() {
        val seenSeconds = 1_800_000_000L
        var now = (seenSeconds + 89L) * 1000L
        gateway.devicesHandler = {
            listOf(sampleDevice(id = "device-1", name = "Phone", lastSeenAt = seenSeconds))
        }
        viewModel.nowMillis = { now }
        viewModel.onVisible()
        viewModel.onForeground()
        settle()
        val active = viewModel.uiState.value.devices.single()
        assertTrue(active.isActiveNow)
        assertEquals(
            context.getString(R.string.account_deviceActiveNow),
            active.lastActiveLabel
        )

        now = (seenSeconds + 91L) * 1000L
        advanceClock()
        settle()
        val stale = viewModel.uiState.value.devices.single()
        assertFalse(stale.isActiveNow)
        assertEquals(
            context.getString(R.string.account_deviceLastActive, "1 minute ago"),
            stale.lastActiveLabel
        )
    }
}
