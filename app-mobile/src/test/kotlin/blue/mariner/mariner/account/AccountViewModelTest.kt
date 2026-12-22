package blue.mariner.mariner.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads profile stats devices and sessions independently when one fails`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.statsHandler = { throw MarinerError.Server(500, "raw") }
        gateway.devicesHandler = { listOf(sampleDevice(id = "device-1", name = "Phone")) }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1", isCurrent = true)) }
        val session = AccountFakeSessionGateway(accountSession(displayName = "Alex"))
        val viewModel = createViewModel(gateway, session)

        val state = viewModel.uiState.awaitState {
            it.profile != null && it.devicesLoaded && it.sessionsLoaded && !it.statsLoading
        }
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
    fun `stats refresh preserves loaded data on failure and retry recovers`() = runTest {
        val gateway = FakeAccountGateway()
        var calls = 0
        gateway.statsHandler = {
            calls += 1
            when (calls) {
                1 -> sampleStats(watchedSeconds = 5400L, completed = 2L)
                2 -> throw MarinerError.Network(IOException("offline"))
                else -> sampleStats(watchedSeconds = 7200L, completed = 5L)
            }
        }
        val viewModel = createViewModel(gateway, AccountFakeSessionGateway())
        val initial = viewModel.uiState.awaitState { it.stats != null }.stats
        assertEquals("1.5 h", initial?.watchedTime)

        viewModel.retryStats()
        val failed = viewModel.uiState.awaitState {
            !it.statsLoading && it.statsError != null
        }
        assertEquals("1.5 h", failed.stats?.watchedTime)
        assertEquals(context.getString(R.string.errors_offline), failed.statsError)

        viewModel.retryStats()
        val recovered = viewModel.uiState.awaitState {
            !it.statsLoading && it.statsError == null && it.stats?.watchedTime == "2 h"
        }
        assertEquals("5", recovered.stats?.completedItems)
        assertEquals(3, gateway.statsCalls)
    }

    @Test
    fun `profile update trims preserves avatar clears errors and reports success`() = runTest {
        val gateway = FakeAccountGateway()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.profileHandler = { name, avatar ->
            started.complete(Unit)
            gate.await()
            sampleProfile(
                displayName = name,
                kind = "kid",
                avatarKey = avatar,
                maxContentRating = "PG"
            )
        }
        val session = AccountFakeSessionGateway(
            accountSession(displayName = "Alex", avatarKey = "12-1")
        )
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.profile != null }

        viewModel.onDisplayNameChange("  ")
        viewModel.saveProfile()
        assertEquals(
            context.getString(R.string.account_profileNameRequired),
            viewModel.uiState.value.profileError
        )
        assertTrue(gateway.profileCalls.isEmpty())

        viewModel.onDisplayNameChange("  Renamed  ")
        viewModel.saveProfile()
        started.await()
        assertTrue(viewModel.uiState.value.isSavingProfile)
        assertNull(viewModel.uiState.value.profileError)
        viewModel.saveProfile()
        assertEquals(1, gateway.profileCalls.size)
        gate.complete(Unit)

        val saved = viewModel.uiState.awaitState {
            !it.isSavingProfile && it.profileNotice != null
        }
        assertEquals("Renamed", saved.profile?.displayName)
        assertEquals("Renamed", saved.editDisplayName)
        assertEquals("12-1", saved.profile?.avatarKey)
        assertEquals(context.getString(R.string.account_kindKid), saved.profile?.personaLabel)
        assertEquals("PG", saved.profile?.contentLimitLabel)
        assertEquals(
            context.getString(R.string.account_profileSaved),
            saved.profileNotice
        )
        assertEquals(listOf("Renamed" to "12-1"), gateway.profileCalls)

        viewModel.onDisplayNameChange("Changed")
        viewModel.resetEditProfile()
        assertEquals("Renamed", viewModel.uiState.value.editDisplayName)
        assertNull(viewModel.uiState.value.profileNotice)
    }

    @Test
    fun `profile maps validation network and 422 errors and routes 401 expiry once`() = runTest {
        val gateway = FakeAccountGateway()
        var mode = 0
        gateway.profileHandler = { _, _ ->
            when (mode) {
                0 -> throw MarinerError.Server(422, "bad avatar", "unprocessable_entity")
                1 -> throw MarinerError.Network(IOException("offline"))
                else -> throw MarinerError.Unauthorized()
            }
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.profile != null }
        viewModel.onDisplayNameChange("Renamed")

        viewModel.saveProfile()
        val invalid = viewModel.uiState.awaitState {
            !it.isSavingProfile && it.profileError != null
        }
        assertEquals(context.getString(R.string.account_profileInvalid), invalid.profileError)

        viewModel.onDisplayNameChange("Again")
        assertNull(viewModel.uiState.value.profileError)
        mode = 1
        viewModel.saveProfile()
        val offline = viewModel.uiState.awaitState {
            !it.isSavingProfile && it.profileError == context.getString(R.string.errors_offline)
        }
        assertEquals(context.getString(R.string.errors_offline), offline.profileError)

        mode = 2
        viewModel.onDisplayNameChange("Expired")
        viewModel.saveProfile()
        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == AccountUiState()
        }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `password success clears fields and wrong current password stays a form error`() = runTest {
        val gateway = FakeAccountGateway()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.passwordHandler = { _, _ ->
            started.complete(Unit)
            gate.await()
            blue.mariner.mariner.core.api.ChangePasswordResponse("password_changed")
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.profile != null }

        viewModel.changePassword()
        assertEquals(
            context.getString(R.string.account_passwordRequired),
            viewModel.uiState.value.passwordError
        )
        assertTrue(gateway.passwordCalls.isEmpty())

        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("short")
        viewModel.changePassword()
        assertEquals(
            context.getString(R.string.account_passwordTooShort),
            viewModel.uiState.value.passwordError
        )
        assertTrue(gateway.passwordCalls.isEmpty())

        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("newpass12")
        viewModel.changePassword()
        started.await()
        assertTrue(viewModel.uiState.value.isChangingPassword)
        viewModel.changePassword()
        assertEquals(1, gateway.passwordCalls.size)
        gate.complete(Unit)

        val changed = viewModel.uiState.awaitState {
            !it.isChangingPassword && it.passwordNotice != null
        }
        assertEquals(AccountPasswordForm(), changed.password)
        assertEquals(
            context.getString(R.string.account_passwordChanged),
            changed.passwordNotice
        )
        assertNull(changed.passwordError)
        assertEquals(listOf("current" to "newpass12"), gateway.passwordCalls)

        gateway.passwordHandler = { _, _ ->
            throw MarinerError.Server(401, "invalid username or password", "unauthorized")
        }
        viewModel.onCurrentPasswordChange("wrong")
        viewModel.onNewPasswordChange("newpass12")
        viewModel.changePassword()
        val wrong = viewModel.uiState.awaitState {
            !it.isChangingPassword && it.passwordError != null
        }
        assertEquals(context.getString(R.string.account_wrongPassword), wrong.passwordError)
        assertEquals("wrong", wrong.password.current)
        assertEquals("newpass12", wrong.password.next)
        assertEquals(0, session.unauthorizedCalls)
        assertTrue(session.session.value != null)

        val cases = listOf(
            MarinerError.Server(422, "too short") to R.string.account_passwordTooShort,
            MarinerError.Server(429, "slow") to R.string.errors_rateLimited,
            MarinerError.Network(IOException("offline")) to R.string.errors_offline,
            MarinerError.Server(500, "boom") to R.string.account_passwordFailed
        )
        cases.forEach { (error, expected) ->
            gateway.passwordHandler = { _, _ -> throw error }
            viewModel.onCurrentPasswordChange("current")
            viewModel.onNewPasswordChange("nextpass")
            viewModel.changePassword()
            val failed = viewModel.uiState.awaitState {
                !it.isChangingPassword && it.passwordError != null
            }
            assertEquals(context.getString(expected), failed.passwordError)
        }

        gateway.passwordHandler = { _, _ -> throw MarinerError.Unauthorized() }
        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("nextpass")
        viewModel.changePassword()
        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == AccountUiState()
        }
        assertNull(session.session.value)
    }

    @Test
    fun `simultaneous section 401 routes expiry once`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.statsHandler = { throw MarinerError.Unauthorized() }
        gateway.devicesHandler = { throw MarinerError.Unauthorized() }
        gateway.sessionsHandler = { throw MarinerError.Unauthorized() }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)

        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == AccountUiState()
        }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertNull(viewModel.uiState.value.statsError)
        assertNull(viewModel.uiState.value.devicesError)
        assertNull(viewModel.uiState.value.sessionsError)
    }

    @Test
    fun `device rename merge and revoke stay busy per involved device and reload`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.devicesHandler = {
            listOf(
                sampleDevice(id = "device-1", name = "Phone"),
                sampleDevice(id = "device-2", name = "TV")
            )
        }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1")) }
        val renameGate = CompletableDeferred<Unit>()
        val renameStarted = CompletableDeferred<Unit>()
        gateway.renameHandler = { _, _ ->
            renameStarted.complete(Unit)
            renameGate.await()
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState {
            it.devicesLoaded && it.sessionsLoaded
        }

        viewModel.renameDevice("device-1", "  ")
        renameStarted.await()
        assertEquals(setOf("device-1"), viewModel.uiState.value.busyDeviceIds)
        viewModel.renameDevice("device-1", "Other")
        assertEquals(1, gateway.renamedDevices.size)
        renameGate.complete(Unit)
        val renamed = viewModel.uiState.awaitState {
            it.busyDeviceIds.isEmpty() &&
                gateway.renamedDevices.size == 1 &&
                gateway.sessionsCalls == 2
        }
        assertEquals(listOf("device-1" to null), gateway.renamedDevices)
        assertEquals(2, gateway.devicesCalls)
        assertEquals(2, renamed.devices.size)

        val mergeGate = CompletableDeferred<Unit>()
        val mergeStarted = CompletableDeferred<Unit>()
        gateway.mergeHandler = { _, _ ->
            mergeStarted.complete(Unit)
            mergeGate.await()
        }
        viewModel.mergeDevice("device-1", "device-2")
        mergeStarted.await()
        assertEquals(setOf("device-1", "device-2"), viewModel.uiState.value.busyDeviceIds)
        viewModel.mergeDevice("device-1", "device-2")
        assertEquals(1, gateway.mergedDevices.size)
        mergeGate.complete(Unit)
        viewModel.uiState.awaitState {
            it.busyDeviceIds.isEmpty() &&
                gateway.mergedDevices.size == 1 &&
                gateway.sessionsCalls == 3
        }
        assertEquals(listOf("device-1" to "device-2"), gateway.mergedDevices)

        val revokeGate = CompletableDeferred<Unit>()
        val revokeStarted = CompletableDeferred<Unit>()
        gateway.revokeDeviceHandler = {
            revokeStarted.complete(Unit)
            revokeGate.await()
        }
        viewModel.revokeDevice("device-1")
        revokeStarted.await()
        assertEquals(setOf("device-1"), viewModel.uiState.value.busyDeviceIds)
        revokeGate.complete(Unit)
        viewModel.uiState.awaitState {
            it.busyDeviceIds.isEmpty() &&
                gateway.revokedDevices.size == 1 &&
                gateway.sessionsCalls == 4
        }
        assertEquals(listOf("device-1"), gateway.revokedDevices)
        assertEquals(4, gateway.devicesCalls)
    }

    @Test
    fun `device action errors are typed inline and clear on retry`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.devicesHandler = { listOf(sampleDevice(id = "device-1", name = "Phone")) }
        gateway.renameHandler = { _, _ ->
            throw MarinerError.Server(404, "device not found", "not_found")
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.devicesLoaded }

        viewModel.renameDevice("device-1", "New")
        val failed = viewModel.uiState.awaitState {
            it.busyDeviceIds.isEmpty() && it.devicesActionError != null
        }
        assertEquals(context.getString(R.string.account_deviceNotFound), failed.devicesActionError)
        assertEquals(1, failed.devices.size)

        gateway.renameHandler = { _, _ -> }
        viewModel.retryDevices()
        val retried = viewModel.uiState.awaitState {
            !it.devicesLoading && it.devicesActionError == null && gateway.devicesCalls == 2
        }
        assertEquals(1, retried.devices.size)

        gateway.revokeDeviceHandler = { _ -> throw MarinerError.Unauthorized() }
        viewModel.revokeDevice("device-1")
        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == AccountUiState()
        }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `sessions revoke skips current reloads and maps 404 and 401`() = runTest {
        val gateway = FakeAccountGateway()
        var sessionsLoads = 0
        gateway.sessionsHandler = {
            sessionsLoads += 1
            if (sessionsLoads == 1) {
                listOf(
                    sampleSession(id = "current", isCurrent = true),
                    sampleSession(id = "other", isCurrent = false)
                )
            } else {
                listOf(sampleSession(id = "current", isCurrent = true))
            }
        }
        val revokeGate = CompletableDeferred<Unit>()
        val revokeStarted = CompletableDeferred<Unit>()
        gateway.revokeSessionHandler = { _ ->
            revokeStarted.complete(Unit)
            revokeGate.await()
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.sessionsLoaded }

        viewModel.revokeSession("current")
        assertTrue(gateway.revokedSessions.isEmpty())
        viewModel.revokeSession("other")
        revokeStarted.await()
        assertEquals(setOf("other"), viewModel.uiState.value.busySessionIds)
        viewModel.revokeSession("other")
        assertEquals(1, gateway.revokedSessions.size)
        revokeGate.complete(Unit)
        val reloaded = viewModel.uiState.awaitState {
            it.busySessionIds.isEmpty() && gateway.sessionsCalls == 2
        }
        assertEquals(listOf("current"), reloaded.sessions.map { it.id })
        assertEquals(listOf("other"), gateway.revokedSessions)

        val errorGateway = FakeAccountGateway()
        errorGateway.sessionsHandler = {
            listOf(
                sampleSession(id = "current", isCurrent = true),
                sampleSession(id = "other", isCurrent = false)
            )
        }
        errorGateway.revokeSessionHandler = { _ ->
            throw MarinerError.Server(404, "session not found", "not_found")
        }
        val errorSession = AccountFakeSessionGateway()
        val errorViewModel = createViewModel(errorGateway, errorSession)
        errorViewModel.uiState.awaitState { it.sessionsLoaded }
        errorViewModel.revokeSession("other")
        val failed = errorViewModel.uiState.awaitState {
            it.busySessionIds.isEmpty() && it.sessionsActionError != null
        }
        assertEquals(
            context.getString(R.string.account_sessionNotFound),
            failed.sessionsActionError
        )
        assertEquals(2, failed.sessions.size)

        errorGateway.revokeSessionHandler = { _ -> throw MarinerError.Unauthorized() }
        errorViewModel.revokeSession("other")
        errorViewModel.uiState.awaitState {
            errorSession.unauthorizedCalls == 1 && it == AccountUiState()
        }
        assertEquals(1, errorSession.unauthorizedCalls)
    }

    @Test
    fun `account switch resets forms cancels stale loads and ignores stale mutations`() = runTest {
        val gateway = FakeAccountGateway()
        val staleStatsGate = CompletableDeferred<Unit>()
        var loads = 0
        gateway.statsHandler = {
            loads += 1
            if (loads == 1) {
                staleStatsGate.await()
                sampleStats(watchedSeconds = 3600L)
            } else {
                sampleStats(watchedSeconds = 7200L)
            }
        }
        val renameGate = CompletableDeferred<Unit>()
        val renameStarted = CompletableDeferred<Unit>()
        gateway.renameHandler = { _, _ ->
            renameStarted.complete(Unit)
            renameGate.await()
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.onDisplayNameChange("Typing")
        viewModel.onCurrentPasswordChange("secret")
        viewModel.onNewPasswordChange("newsecret")
        // Start a mutation before switching accounts so its late reload is fenced.
        viewModel.uiState.awaitState { it.devicesLoaded }
        viewModel.renameDevice("device-old", "Old")
        renameStarted.await()

        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            displayName = "Other",
            profileId = "profile-2",
            avatarKey = null
        )
        val switched = viewModel.uiState.awaitState {
            it.profile?.displayName == "Other" && it.stats?.watchedTime == "2 h" && !it.statsLoading
        }
        assertEquals("Other", switched.editDisplayName)
        assertEquals(AccountPasswordForm(), switched.password)
        assertTrue(switched.busyDeviceIds.isEmpty())
        assertNull(switched.profileError)
        assertNull(switched.profileNotice)
        staleStatsGate.complete(Unit)
        renameGate.complete(Unit)
        viewModel.uiState.awaitState {
            !it.statsLoading && it.stats?.watchedTime == "2 h"
        }
        assertEquals("2 h", viewModel.uiState.value.stats?.watchedTime)
        assertEquals("Other", viewModel.uiState.value.profile?.displayName)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `devices invalidation refreshes loaded sections only while visible and foreground`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val gateway = FakeAccountGateway()
                gateway.devicesHandler = { listOf(sampleDevice(id = "device-1")) }
                gateway.sessionsHandler = { listOf(sampleSession(id = "session-1")) }
                val invalidations = ViewerInvalidationBus()
                val viewModel = createViewModel(
                    gateway,
                    AccountFakeSessionGateway(),
                    invalidations = invalidations
                )
                runCurrent()
                assertEquals(1, gateway.devicesCalls)
                assertEquals(1, gateway.sessionsCalls)
                assertEquals(1, gateway.statsCalls)

                viewModel.onVisible()
                viewModel.onForeground()
                runCurrent()
                val devicesAfterForeground = gateway.devicesCalls
                val sessionsAfterForeground = gateway.sessionsCalls
                val statsAfterForeground = gateway.statsCalls

                invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
                runCurrent()
                assertEquals(devicesAfterForeground + 1, gateway.devicesCalls)
                assertEquals(sessionsAfterForeground + 1, gateway.sessionsCalls)
                assertEquals(statsAfterForeground, gateway.statsCalls)

                viewModel.onHidden()
                invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
                runCurrent()
                assertEquals(devicesAfterForeground + 1, gateway.devicesCalls)
                assertEquals(sessionsAfterForeground + 1, gateway.sessionsCalls)

                viewModel.onVisible()
                viewModel.onBackground()
                invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
                runCurrent()
                assertEquals(devicesAfterForeground + 1, gateway.devicesCalls)
                assertEquals(sessionsAfterForeground + 1, gateway.sessionsCalls)
            } finally {
                Dispatchers.resetMain()
            }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `devices invalidation ignores unloaded lists`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val gateway = FakeAccountGateway()
            gateway.devicesHandler = { throw MarinerError.Server(500, "down") }
            gateway.sessionsHandler = { throw MarinerError.Server(500, "down") }
            val invalidations = ViewerInvalidationBus()
            val viewModel = createViewModel(
                gateway,
                AccountFakeSessionGateway(),
                invalidations = invalidations
            )
            runCurrent()
            viewModel.onVisible()
            viewModel.onForeground()
            runCurrent()
            val deviceCalls = gateway.devicesCalls
            val sessionCalls = gateway.sessionsCalls

            invalidations.signal(setOf(ViewerInvalidationTarget.Devices))
            runCurrent()

            assertEquals(deviceCalls, gateway.devicesCalls)
            assertEquals(sessionCalls, gateway.sessionsCalls)
            assertFalse(viewModel.uiState.value.devicesLoaded)
            assertFalse(viewModel.uiState.value.sessionsLoaded)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `profile persistence failure surfaces warning instead of success notice`() = runTest {
        val gateway = FakeAccountGateway()
        val session = AccountFakeSessionGateway(accountSession(displayName = "Alex"))
        gateway.profileHandler = { name, avatar ->
            session.noticeState.value = SessionNotice.SessionNotSaved
            sampleProfile(displayName = name, avatarKey = avatar)
        }
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.profile != null }

        viewModel.onDisplayNameChange("Renamed")
        viewModel.saveProfile()

        val saved = viewModel.uiState.awaitState {
            !it.isSavingProfile && (it.profileError != null || it.profileNotice != null)
        }
        assertEquals("Renamed", saved.profile?.displayName)
        assertEquals(
            context.getString(R.string.account_profileNotStored),
            saved.profileError
        )
        assertNull(saved.profileNotice)
        assertTrue(session.session.value != null)
    }

    @Test
    fun `concurrent disjoint device actions finish and clear their own pending ids`() = runTest {
        val gateway = FakeAccountGateway()
        val renamed = mutableMapOf<String, String?>()
        gateway.devicesHandler = {
            listOf(
                sampleDevice(id = "device-1", name = renamed["device-1"] ?: "Phone"),
                sampleDevice(id = "device-2", name = renamed["device-2"] ?: "TV")
            )
        }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1", isCurrent = true)) }
        val gateA = CompletableDeferred<Unit>()
        val startedA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        val startedB = CompletableDeferred<Unit>()
        gateway.renameHandler = { id, name ->
            if (id == "device-1") {
                startedA.complete(Unit)
                gateA.await()
            } else {
                startedB.complete(Unit)
                gateB.await()
            }
            renamed[id] = name
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.devicesLoaded && it.sessionsLoaded }

        viewModel.renameDevice("device-1", "Den")
        viewModel.renameDevice("device-2", "Bedroom")
        startedA.await()
        startedB.await()
        assertEquals(setOf("device-1", "device-2"), viewModel.uiState.value.busyDeviceIds)

        gateA.complete(Unit)
        val afterFirst = viewModel.uiState.awaitState { "device-1" !in it.busyDeviceIds }
        assertEquals(setOf("device-2"), afterFirst.busyDeviceIds)

        gateB.complete(Unit)
        val finished = viewModel.uiState.awaitState {
            it.busyDeviceIds.isEmpty() &&
                it.devices.any { device ->
                    device.id == "device-1" && device.displayName == "Den"
                } &&
                it.devices.any { device ->
                    device.id == "device-2" &&
                        device.displayName == "Bedroom"
                }
        }
        assertEquals(
            mapOf("device-1" to "Den", "device-2" to "Bedroom"),
            gateway.renamedDevices.toMap()
        )
        assertNull(finished.devicesActionError)
        assertTrue(finished.busyDeviceIds.isEmpty())
    }

    @Test
    fun `concurrent session revokes finish and clear both pending ids`() = runTest {
        val gateway = FakeAccountGateway()
        val completed = mutableSetOf<String>()
        gateway.sessionsHandler = {
            listOf(
                sampleSession(id = "current", isCurrent = true),
                sampleSession(id = "session-1", isCurrent = false),
                sampleSession(id = "session-2", isCurrent = false)
            ).filter { it.id == "current" || it.id !in completed }
        }
        val gateA = CompletableDeferred<Unit>()
        val startedA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        val startedB = CompletableDeferred<Unit>()
        gateway.revokeSessionHandler = { id ->
            if (id == "session-1") {
                startedA.complete(Unit)
                gateA.await()
            } else {
                startedB.complete(Unit)
                gateB.await()
            }
            completed += id
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.sessionsLoaded }

        viewModel.revokeSession("session-1")
        viewModel.revokeSession("session-2")
        startedA.await()
        startedB.await()
        assertEquals(setOf("session-1", "session-2"), viewModel.uiState.value.busySessionIds)

        gateA.complete(Unit)
        val afterFirst = viewModel.uiState.awaitState { "session-1" !in it.busySessionIds }
        assertEquals(setOf("session-2"), afterFirst.busySessionIds)

        gateB.complete(Unit)
        val finished = viewModel.uiState.awaitState {
            it.busySessionIds.isEmpty() &&
                it.sessions.map { sessionUi -> sessionUi.id } == listOf("current")
        }
        assertEquals(setOf("session-1", "session-2"), gateway.revokedSessions.toSet())
        assertNull(finished.sessionsActionError)
    }

    @Test
    fun `manual refresh during a device action cannot overwrite the newer snapshot`() = runTest {
        val gateway = FakeAccountGateway()
        var deviceLoads = 0
        val refreshStarted = CompletableDeferred<Unit>()
        val refreshGate = CompletableDeferred<Unit>()
        val renameStarted = CompletableDeferred<Unit>()
        val renameGate = CompletableDeferred<Unit>()
        gateway.devicesHandler = {
            deviceLoads += 1
            when (deviceLoads) {
                1 -> listOf(sampleDevice(id = "device-1", name = "Old"))
                2 -> {
                    refreshStarted.complete(Unit)
                    refreshGate.await()
                    listOf(sampleDevice(id = "device-1", name = "Old"))
                }
                else -> listOf(sampleDevice(id = "device-1", name = "New"))
            }
        }
        gateway.renameHandler = { _, _ ->
            renameStarted.complete(Unit)
            renameGate.await()
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.devicesLoaded }

        viewModel.renameDevice("device-1", "New")
        renameStarted.await()
        viewModel.refresh()
        refreshStarted.await()
        renameGate.complete(Unit)
        val updated = viewModel.uiState.awaitState {
            it.busyDeviceIds.isEmpty() && it.devices.singleOrNull()?.displayName == "New"
        }
        assertEquals("New", updated.devices.single().displayName)
        refreshGate.complete(Unit)
        assertEquals("New", viewModel.uiState.value.devices.single().displayName)
        assertTrue(viewModel.uiState.value.busyDeviceIds.isEmpty())
    }

    @Test
    fun `password change reloads loaded devices and sessions after success`() = runTest {
        val gateway = FakeAccountGateway()
        var deviceLoads = 0
        var sessionLoads = 0
        gateway.devicesHandler = {
            deviceLoads += 1
            listOf(sampleDevice(id = "device-$deviceLoads", name = "Device $deviceLoads"))
        }
        gateway.sessionsHandler = {
            sessionLoads += 1
            if (sessionLoads == 1) {
                listOf(
                    sampleSession(id = "current", isCurrent = true),
                    sampleSession(id = "other", isCurrent = false)
                )
            } else {
                listOf(sampleSession(id = "current", isCurrent = true))
            }
        }
        val session = AccountFakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.uiState.awaitState { it.devicesLoaded && it.sessionsLoaded }
        assertEquals(1, deviceLoads)
        assertEquals(1, sessionLoads)

        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("newpass12")
        viewModel.changePassword()

        val reloaded = viewModel.uiState.awaitState {
            !it.isChangingPassword &&
                it.passwordNotice != null &&
                deviceLoads == 2 &&
                sessionLoads == 2 &&
                !it.devicesLoading &&
                !it.sessionsLoading
        }
        assertEquals(2, deviceLoads)
        assertEquals(2, sessionLoads)
        assertEquals(listOf("current"), reloaded.sessions.map { it.id })
        assertEquals(listOf("device-2"), reloaded.devices.map { it.id })
    }

    @Test
    fun `unexpected password 401 wording and probe failure stay form errors without sign out`() =
        runTest {
            val gateway = FakeAccountGateway()
            val session = AccountFakeSessionGateway()
            val viewModel = createViewModel(gateway, session)
            viewModel.uiState.awaitState { it.profile != null }

            gateway.passwordHandler = { _, _ ->
                throw MarinerError.Server(401, "mot de passe actuel incorrect", "unauthorized")
            }
            viewModel.onCurrentPasswordChange("wrong")
            viewModel.onNewPasswordChange("newpass12")
            viewModel.changePassword()
            val localized = viewModel.uiState.awaitState {
                !it.isChangingPassword && it.passwordError != null
            }
            assertEquals(context.getString(R.string.account_wrongPassword), localized.passwordError)
            assertEquals("wrong", localized.password.current)
            assertEquals(0, session.unauthorizedCalls)
            assertTrue(session.session.value != null)

            gateway.passwordHandler =
                { _, _ -> throw MarinerError.Network(IOException("probe offline")) }
            viewModel.onCurrentPasswordChange("current")
            viewModel.onNewPasswordChange("newpass12")
            viewModel.changePassword()
            val offline = viewModel.uiState.awaitState {
                !it.isChangingPassword &&
                    it.passwordError == context.getString(R.string.errors_offline)
            }
            assertEquals("current", offline.password.current)
            assertEquals("newpass12", offline.password.next)
            assertNull(offline.passwordNotice)
            assertEquals(0, session.unauthorizedCalls)
            assertTrue(session.session.value != null)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `device activity label updates while the screen stays open past ninety seconds`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val gateway = FakeAccountGateway()
                val seenSeconds = 1_800_000_000L
                var now = (seenSeconds + 89L) * 1000L
                gateway.devicesHandler = {
                    listOf(sampleDevice(id = "device-1", name = "Phone", lastSeenAt = seenSeconds))
                }
                val viewModel = createViewModel(gateway, AccountFakeSessionGateway())
                viewModel.nowMillis = { now }
                viewModel.onVisible()
                viewModel.onForeground()
                runCurrent()
                val active = viewModel.uiState.value.devices.single()
                assertTrue(active.isActiveNow)
                assertEquals(
                    context.getString(R.string.account_deviceActiveNow),
                    active.lastActiveLabel
                )

                now = (seenSeconds + 91L) * 1000L
                advanceTimeBy(30_000L)
                runCurrent()
                val stale = viewModel.uiState.value.devices.single()
                assertFalse(stale.isActiveNow)
                assertEquals(
                    context.getString(R.string.account_deviceLastActive, "1 minute ago"),
                    stale.lastActiveLabel
                )
            } finally {
                Dispatchers.resetMain()
            }
        }

    private fun createViewModel(
        gateway: FakeAccountGateway,
        session: AccountFakeSessionGateway,
        invalidations: ViewerInvalidationBus = ViewerInvalidationBus(),
        themeStore: blue.mariner.mariner.theme.ThemeStore = FakeThemeStore()
    ): AccountViewModel = AccountViewModel(
        accountGateway = gateway,
        sessionGateway = session,
        mapper = AccountUiMapper(context),
        errorMessages = MarinerErrorMessages(context),
        invalidations = invalidations,
        context = context,
        themeStore = themeStore
    )
}
