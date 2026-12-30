package blue.mariner.mariner.downloads

import blue.mariner.mariner.R
import blue.mariner.mariner.offline.offlineTestSession
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsRequestsTest {
    private val session = offlineTestSession()
    private val gateway = FakeOfflineDownloadsGateway()
    private val requests = DownloadsRequests(gateway) { 500L }

    @Test
    fun `missing copy one millisecond before expiry still reports missing`() = runTest {
        val error = requests.localPlaybackError(session, sampleDownloadEntity(expiresAt = 501L))
        assertEquals(R.string.downloads_errorLocalMissing, error)
        assertEquals(listOf(session), gateway.restoreRequests)
    }

    @Test
    fun `replacement during restore prevents old refresh starting a new sync`() = runTest {
        var current = true
        val restore = gateway.restoreHandler
        gateway.restoreHandler = {
            current = false
            restore(it)
        }
        requests.refresh(session, wasPending = false) { current }
        assertEquals(listOf(session), gateway.restoreRequests)
        assertTrue(gateway.syncRequests.isEmpty())
    }

    @Test
    fun `failed restore keeps purge blocking sync until cleanup is confirmed`() = runTest {
        val restore = gateway.restoreHandler
        gateway.restoreHandler = { throw IOException() }
        val blocked = requests.refresh(session, wasPending = true)
        assertTrue(blocked.pendingPurge)
        assertEquals(offlineFailure(), blocked.failure)
        assertTrue(gateway.syncRequests.isEmpty())

        gateway.restoreHandler = restore
        gateway.syncHandler = { throw IOException() }
        val cleared = requests.refresh(session, wasPending = blocked.pendingPurge)
        assertFalse(cleared.pendingPurge)
        assertEquals(offlineFailure(), cleared.failure)
        assertEquals(listOf(session), gateway.syncRequests)
    }

    @Test
    fun `cancelled copy lookup skips catalogue recovery`() = runTest {
        val cancelled = CancellationException()
        gateway.localCopyHandler = { _, _ -> throw cancelled }
        val result = runCatching { requests.localPlaybackError(session, sampleDownloadEntity()) }
        assertSame(cancelled, result.exceptionOrNull())
        assertTrue(gateway.restoreRequests.isEmpty())
    }

    @Test
    fun `cancelled delete propagates instead of reporting local failure`() = runTest {
        val cancelled = CancellationException()
        gateway.deleteHandler = { _, _, _ -> throw cancelled }
        val result = runCatching { requests.delete(session, "item-1", "download-1") }
        assertSame(cancelled, result.exceptionOrNull())
    }
}
