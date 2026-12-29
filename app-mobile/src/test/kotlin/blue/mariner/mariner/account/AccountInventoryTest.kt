package blue.mariner.mariner.account

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class AccountInventoryTest : AccountViewModelFixture() {
    @Test
    fun `device rename merge and revoke stay busy per involved device and reload`() {
        gateway.devicesHandler = {
            listOf(
                sampleDevice(id = "device-1", name = "Phone"),
                sampleDevice(id = "device-2", name = "TV")
            )
        }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1")) }
        val renameGate = CompletableDeferred<Unit>()
        gateway.renameHandler = { _, _ ->
            renameGate.await()
        }
        settle()

        viewModel.renameDevice("device-1", "  ")
        settle()
        assertEquals(setOf("device-1"), viewModel.uiState.value.busyDeviceIds)
        viewModel.renameDevice("device-1", "Other")
        assertEquals(1, gateway.renamedDevices.size)
        renameGate.complete(Unit)
        val renamed = settle()
        assertTrue(renamed.busyDeviceIds.isEmpty())
        assertEquals(2, gateway.sessionsCalls)
        assertEquals(listOf("device-1" to null), gateway.renamedDevices)
        assertEquals(2, gateway.devicesCalls)
        assertEquals(2, renamed.devices.size)

        val mergeGate = CompletableDeferred<Unit>()
        gateway.mergeHandler = { _, _ ->
            mergeGate.await()
        }
        viewModel.mergeDevice("device-1", "device-2")
        settle()
        assertEquals(setOf("device-1", "device-2"), viewModel.uiState.value.busyDeviceIds)
        viewModel.mergeDevice("device-1", "device-2")
        assertEquals(1, gateway.mergedDevices.size)
        mergeGate.complete(Unit)
        assertTrue(settle().busyDeviceIds.isEmpty())
        assertEquals(3, gateway.sessionsCalls)
        assertEquals(listOf("device-1" to "device-2"), gateway.mergedDevices)

        val revokeGate = CompletableDeferred<Unit>()
        gateway.revokeDeviceHandler = {
            revokeGate.await()
        }
        viewModel.revokeDevice("device-1")
        settle()
        assertEquals(setOf("device-1"), viewModel.uiState.value.busyDeviceIds)
        revokeGate.complete(Unit)
        assertTrue(settle().busyDeviceIds.isEmpty())
        assertEquals(4, gateway.sessionsCalls)
        assertEquals(listOf("device-1"), gateway.revokedDevices)
        assertEquals(4, gateway.devicesCalls)
    }

    @Test
    fun `device action errors are typed inline and clear on retry`() {
        gateway.devicesHandler = { listOf(sampleDevice(id = "device-1", name = "Phone")) }
        gateway.renameHandler = { _, _ ->
            throw MarinerError.Server(404, "device not found", "not_found")
        }
        settle()

        viewModel.renameDevice("device-1", "New")
        val failed = settle()
        assertTrue(failed.busyDeviceIds.isEmpty())
        assertEquals(context.getString(R.string.account_deviceNotFound), failed.devicesActionError)
        assertEquals(1, failed.devices.size)

        gateway.renameHandler = { _, _ -> }
        viewModel.retryDevices()
        val retried = settle()
        assertNull(retried.devicesActionError)
        assertEquals(2, gateway.devicesCalls)
        assertEquals(1, retried.devices.size)

        gateway.revokeDeviceHandler = { _ -> throw MarinerError.Unauthorized() }
        viewModel.revokeDevice("device-1")
        assertExpired()
    }

    @Test
    fun `session revoke skips current and reloads after success`() {
        sessionsBeforeAndAfterRevoke()
        val revokeGate = CompletableDeferred<Unit>()
        gateway.revokeSessionHandler = { _ ->
            revokeGate.await()
        }
        settle()

        viewModel.revokeSession("current")
        settle()
        assertTrue(gateway.revokedSessions.isEmpty())
        viewModel.revokeSession("other")
        settle()
        assertEquals(setOf("other"), viewModel.uiState.value.busySessionIds)
        viewModel.revokeSession("other")
        assertEquals(1, gateway.revokedSessions.size)
        revokeGate.complete(Unit)
        val reloaded = settle()
        assertTrue(reloaded.busySessionIds.isEmpty())
        assertEquals(2, gateway.sessionsCalls)
        assertEquals(listOf("current"), reloaded.sessions.map { it.id })
        assertEquals(listOf("other"), gateway.revokedSessions)
    }

    @Test
    fun `retry replaces a post-revoke read without exposing its late expiry`() {
        val gate = CompletableDeferred<Unit>()
        gateway.sessionsHandler = {
            when (gateway.sessionsCalls) {
                1 -> listOf(sampleSession(id = "other"))
                2 -> {
                    withContext(NonCancellable) { gate.await() }
                    throw MarinerError.Unauthorized()
                }
                else -> listOf(sampleSession(id = "new"))
            }
        }
        settle()
        viewModel.revokeSession("other")
        assertEquals(setOf("other"), settle().busySessionIds)
        assertEquals(2, gateway.sessionsCalls)

        viewModel.retrySessions()
        assertEquals("new", settle().sessions.single().id)
        gate.complete(Unit)
        val state = settle()
        assertEquals("new", state.sessions.single().id)
        assertTrue(state.busySessionIds.isEmpty())
        assertNull(state.sessionsActionError)
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `session revoke preserves rows on 404 and routes expiry on 401`() {
        gateway.sessionsHandler = {
            listOf(
                sampleSession(id = "current", isCurrent = true),
                sampleSession(id = "other", isCurrent = false)
            )
        }
        gateway.revokeSessionHandler = { _ ->
            throw MarinerError.Server(404, "session not found", "not_found")
        }
        settle()
        viewModel.revokeSession("other")
        val failed = settle()
        assertTrue(failed.busySessionIds.isEmpty())
        assertEquals(
            context.getString(R.string.account_sessionNotFound),
            failed.sessionsActionError
        )
        assertEquals(2, failed.sessions.size)

        gateway.revokeSessionHandler = { _ -> throw MarinerError.Unauthorized() }
        viewModel.revokeSession("other")
        assertExpired()
    }

    @Test
    fun `concurrent disjoint device actions finish and clear their own pending ids`() {
        val renamed = mutableMapOf<String, String?>()
        gateway.devicesHandler = {
            listOf(
                sampleDevice(id = "device-1", name = renamed["device-1"] ?: "Phone"),
                sampleDevice(id = "device-2", name = renamed["device-2"] ?: "TV")
            )
        }
        gateway.sessionsHandler = { listOf(sampleSession(id = "session-1", isCurrent = true)) }
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        gateway.renameHandler = { id, name ->
            if (id == "device-1") {
                gateA.await()
            } else {
                gateB.await()
            }
            renamed[id] = name
        }
        settle()

        viewModel.renameDevice("device-1", "Den")
        viewModel.renameDevice("device-2", "Bedroom")
        settle()
        assertEquals(setOf("device-1", "device-2"), viewModel.uiState.value.busyDeviceIds)

        gateA.complete(Unit)
        val afterFirst = settle()
        assertEquals(setOf("device-2"), afterFirst.busyDeviceIds)

        gateB.complete(Unit)
        val finished = settle()
        assertEquals(
            mapOf("device-1" to "Den", "device-2" to "Bedroom"),
            finished.devices.associate { it.id to it.displayName }
        )
        assertEquals(
            mapOf("device-1" to "Den", "device-2" to "Bedroom"),
            gateway.renamedDevices.toMap()
        )
        assertNull(finished.devicesActionError)
        assertTrue(finished.busyDeviceIds.isEmpty())
    }

    @Test
    fun `concurrent session revokes finish and clear both pending ids`() {
        val completed = mutableSetOf<String>()
        gateway.sessionsHandler = {
            listOf(
                sampleSession(id = "current", isCurrent = true),
                sampleSession(id = "session-1", isCurrent = false),
                sampleSession(id = "session-2", isCurrent = false)
            ).filter { it.id == "current" || it.id !in completed }
        }
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        gateway.revokeSessionHandler = { id ->
            if (id == "session-1") {
                gateA.await()
            } else {
                gateB.await()
            }
            completed += id
        }
        settle()

        viewModel.revokeSession("session-1")
        viewModel.revokeSession("session-2")
        settle()
        assertEquals(setOf("session-1", "session-2"), viewModel.uiState.value.busySessionIds)

        gateA.complete(Unit)
        val afterFirst = settle()
        assertEquals(setOf("session-2"), afterFirst.busySessionIds)

        gateB.complete(Unit)
        val finished = settle()
        assertEquals(listOf("current"), finished.sessions.map { it.id })
        assertTrue(finished.busySessionIds.isEmpty())
        assertEquals(setOf("session-1", "session-2"), gateway.revokedSessions.toSet())
        assertNull(finished.sessionsActionError)
    }

    @Test
    fun `manual refresh during a device action cannot overwrite the newer snapshot`() {
        val refreshGate = CompletableDeferred<Unit>()
        val renameGate = CompletableDeferred<Unit>()
        gateway.devicesHandler = {
            when (gateway.devicesCalls) {
                1 -> listOf(sampleDevice(id = "device-1", name = "Old"))
                2 -> {
                    withContext(NonCancellable) { refreshGate.await() }
                    listOf(sampleDevice(id = "device-1", name = "Old"))
                }
                else -> listOf(sampleDevice(id = "device-1", name = "New"))
            }
        }
        gateway.renameHandler = { _, _ ->
            renameGate.await()
        }
        settle()

        viewModel.renameDevice("device-1", "New")
        settle()
        viewModel.refresh()
        settle()
        renameGate.complete(Unit)
        val updated = settle()
        assertEquals("New", updated.devices.single().displayName)
        refreshGate.complete(Unit)
        settle()
        assertEquals("New", viewModel.uiState.value.devices.single().displayName)
        assertTrue(viewModel.uiState.value.busyDeviceIds.isEmpty())
    }
}
