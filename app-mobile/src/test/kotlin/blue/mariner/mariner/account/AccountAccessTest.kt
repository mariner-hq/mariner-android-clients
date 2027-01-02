package blue.mariner.mariner.account

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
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
internal class AccountAccessTest : AccountViewModelFixture() {
    @Test
    fun `TV code uses the server alphabet with ASCII case and separator normalization`() {
        for (symbol in "0Oo1Iiſß") {
            assertNull(normalizedTvCode("ABC$symbol-2345"))
        }
        for (symbols in "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".chunked(8)) {
            val canonical = symbols.chunked(4).joinToString("-")
            assertEquals(canonical, normalizedTvCode(canonical))
            assertEquals(canonical, normalizedTvCode(" ${symbols.lowercase()} "))
        }
    }

    @Test
    fun `only valid codes are sent and only one action can be pending`() {
        val viewer = checkNotNull(settle().signOutFence)
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<Triple<SessionSignOutFence, String, Boolean>>()
        gateway.decision = { owner, code, approve ->
            calls += Triple(owner, code, approve)
            gate.await()
        }
        gateway.logout = { error("Concurrent sign-out") }
        for (invalid in listOf("", "abc", "ab!d-2345", "AüCD2345", "234567892", "ABCD1234")) {
            viewModel.decideDevice(viewer, invalid, true)
            assertFalse(settle().accessBusy)
        }
        viewModel.decideDevice(viewer, " ab-cD 2345 ", true)
        viewModel.decideDevice(viewer, "abcd2345", false)
        viewModel.logoutEverywhere(viewer) { error("Concurrent sign-out") }
        assertTrue(settle().accessBusy)
        assertEquals(listOf(Triple(viewer, "ABCD-2345", true)), calls)
        gate.complete(Unit)
        assertEquals(context.getString(R.string.account_tvApproved), settle().accessNotice)
        viewModel.decideDevice(viewer, "efgh5678", false)
        assertEquals(context.getString(R.string.account_tvRejected), settle().accessNotice)
        assertEquals(Triple(viewer, "EFGH-5678", false), calls.last())
    }

    @Test
    fun `failed decisions expose safe feedback without ending the session`() {
        val viewer = checkNotNull(settle().signOutFence)
        for ((status, message) in listOf(
            400 to R.string.account_tvInvalid,
            404 to R.string.account_accessUnsupported,
            409 to R.string.account_accessChanged,
            429 to R.string.errors_rateLimited,
            503 to R.string.errors_requestFailed
        )) {
            gateway.decision = { _, _, _ -> throw MarinerError.Server(status, "raw") }
            viewModel.decideDevice(viewer, "ABCD2345", true)
            assertEquals(context.getString(message), settle().accessError)
            assertEquals(viewer, settle().signOutFence)
        }
    }

    @Test
    fun `global sign-out passes the confirmed viewer to cleanup only after success`() {
        val viewer = checkNotNull(settle().signOutFence)
        val cleared = mutableListOf<SessionSignOutFence>()
        for (status in listOf(405, 409, 500)) {
            gateway.logout = { throw MarinerError.Server(status) }
            viewModel.logoutEverywhere(viewer, cleared::add)
            assertFalse(settle().accessBusy)
            assertTrue(cleared.isEmpty())
        }
        val sent = mutableListOf<SessionSignOutFence>()
        gateway.logout = { sent += it }
        repeat(2) { viewModel.logoutEverywhere(viewer, cleared::add) }
        settle()
        assertEquals(listOf(viewer), sent)
        assertEquals(sent, cleared)
        assertTrue(gateway.revokedDevices.isEmpty())
    }

    @Test
    fun `same-user re-login invalidates queued submissions and late success`() {
        val viewer = checkNotNull(settle().signOutFence)
        val gate = CompletableDeferred<Unit>()
        gateway.logout = { withContext(NonCancellable) { gate.await() } }
        viewModel.logoutEverywhere(viewer) { error("Stale cleanup") }
        settle()
        sessions.relogin()
        gate.complete(Unit)
        assertFalse(settle().accessBusy)
        gateway.decision = { _, _, _ -> error("Stale review") }
        viewModel.decideDevice(viewer, "ABCD2345", true)
        val next = checkNotNull(settle().signOutFence)
        viewModel.decideDevice(next, "ABCD2345", true)
        sessions.relogin()
        assertNull(settle().accessNotice)
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `unauthorized global logout uses fenced expiry`() {
        val viewer = checkNotNull(settle().signOutFence)
        gateway.logout = { throw MarinerError.Unauthorized() }
        viewModel.logoutEverywhere(viewer) { error("Unexpected sign-out") }
        assertExpired()
        assertEquals(listOf(viewer), sessions.expiryAttempts)
    }

    @Test
    fun `unauthorized decision uses fenced expiry`() {
        val viewer = checkNotNull(settle().signOutFence)
        gateway.decision = { _, _, _ -> throw MarinerError.Unauthorized() }
        viewModel.decideDevice(viewer, "ABCD2345", false)
        assertExpired()
        assertEquals(listOf(viewer), sessions.expiryAttempts)
    }
}
