package blue.mariner.mariner.core.offline

import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkManagerDownloadQueueTest {
    @Test
    fun `work request identity is account item and download scoped`() {
        val request = DownloadWorkRequest(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            downloadId = "download-1",
            container = "mp4"
        )
        val same = request.copy()
        val otherServer = request.copy(serverKey = "server-b")
        val otherAccount = request.copy(accountId = "account-2")
        val otherItem = request.copy(itemId = "item-2")
        val otherDownload = request.copy(downloadId = "download-2")

        assertEquals(request.uniqueWorkName, same.uniqueWorkName)
        assertEquals(request.accountTag, same.accountTag)
        assertEquals(request.itemTag, same.itemTag)
        assertNotEquals(request.uniqueWorkName, otherServer.uniqueWorkName)
        assertNotEquals(request.uniqueWorkName, otherAccount.uniqueWorkName)
        assertNotEquals(request.uniqueWorkName, otherItem.uniqueWorkName)
        assertNotEquals(request.uniqueWorkName, otherDownload.uniqueWorkName)
        assertNotEquals(request.accountTag, otherAccount.accountTag)
        assertNotEquals(request.itemTag, otherItem.itemTag)
        assertTrue(request.uniqueWorkName.startsWith("offline-download-"))
        assertTrue(request.accountTag.startsWith("offline-account-"))
        assertNull(request.toWorkData().getString("token"))
        assertNull(request.toWorkData().getString("session_token"))
        assertNull(request.toWorkData().getString("device_token"))

        val data = request.toWorkData()
        assertEquals(request, DownloadWorkRequest.fromWorkData(data))
        assertEquals(
            DownloadWorkRequest(
                serverKey = "server-a",
                accountId = "account-1",
                itemId = "item-1",
                downloadId = "download-1",
                container = ""
            ),
            DownloadWorkRequest.fromWorkData(
                Data.Builder()
                    .putString(DownloadWorkRequest.KEY_SERVER_KEY, "server-a")
                    .putString(DownloadWorkRequest.KEY_ACCOUNT_ID, "account-1")
                    .putString(DownloadWorkRequest.KEY_ITEM_ID, "item-1")
                    .putString(DownloadWorkRequest.KEY_DOWNLOAD_ID, "download-1")
                    .build()
            )
        )
        assertNull(DownloadWorkRequest.fromWorkData(Data.EMPTY))
        assertNull(
            DownloadWorkRequest.fromWorkData(
                Data.Builder()
                    .putString(DownloadWorkRequest.KEY_SERVER_KEY, "server-a")
                    .putString(DownloadWorkRequest.KEY_ACCOUNT_ID, "account-1")
                    .putString(DownloadWorkRequest.KEY_ITEM_ID, "item-1")
                    .putString(DownloadWorkRequest.KEY_DOWNLOAD_ID, " ")
                    .build()
            )
        )
    }

    @Test
    fun `queue builds constrained unique work without tokens and cancels by account`() {
        val scheduler = FakeScheduler()
        val queue = WorkManagerDownloadQueue(scheduler)
        val request = DownloadWorkRequest(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            downloadId = "download-1",
            container = "mp4"
        )

        val firstId = queue.enqueue(request)
        val first = scheduler.enqueued.single()
        assertEquals(request.uniqueWorkName, first.name)
        assertEquals(ExistingWorkPolicy.KEEP, first.policy)
        assertEquals(first.request.id, firstId)
        assertEquals(request.toWorkData(), first.request.workSpec.input)
        assertEquals(
            NetworkType.CONNECTED,
            first.request.workSpec.constraints.requiredNetworkType
        )
        assertEquals(BackoffPolicy.EXPONENTIAL, first.request.workSpec.backoffPolicy)
        assertEquals(
            WorkManagerDownloadQueue.BACKOFF_SECONDS * 1_000L,
            first.request.workSpec.backoffDelayDuration
        )
        assertTrue(first.request.tags.contains(request.accountTag))
        assertTrue(first.request.tags.contains(request.itemTag))
        assertNull(first.request.workSpec.input.getString("token"))
        assertNull(first.request.workSpec.input.getString("session_token"))

        queue.retry(request)
        val retried = scheduler.enqueued.last()
        assertEquals(request.uniqueWorkName, retried.name)
        assertEquals(ExistingWorkPolicy.REPLACE, retried.policy)

        queue.cancel("server-a", "account-1", "item-1", "download-1")
        assertEquals(listOf(request.uniqueWorkName), scheduler.cancelledNames)
        queue.cancelAccount("server-a", "account-1")
        assertEquals(listOf(request.accountTag), scheduler.cancelledTags)
        queue.pruneFinishedWork()
        assertTrue(scheduler.pruned)
    }

    @Test
    fun `runtime registry installs and clears the active runtime`() {
        assertNull(DownloadWorkRuntimeRegistry.current())
        val runtime = FakeRuntime()
        DownloadWorkRuntimeRegistry.install(runtime)
        assertNotNull(DownloadWorkRuntimeRegistry.current())
        assertTrue(DownloadWorkRuntimeRegistry.current() === runtime)
        DownloadWorkRuntimeRegistry.clear()
        assertNull(DownloadWorkRuntimeRegistry.current())
    }

    private class FakeScheduler : DownloadWorkScheduler {
        data class Enqueued(
            val name: String,
            val policy: ExistingWorkPolicy,
            val request: OneTimeWorkRequest
        )

        val enqueued = mutableListOf<Enqueued>()
        val cancelledNames = mutableListOf<String>()
        val cancelledTags = mutableListOf<String>()
        var pruned = false

        override fun enqueueUnique(
            name: String,
            policy: ExistingWorkPolicy,
            request: OneTimeWorkRequest
        ): UUID {
            enqueued.add(Enqueued(name, policy, request))
            return request.id
        }

        override fun cancelUnique(name: String) {
            cancelledNames.add(name)
        }

        override fun cancelByTag(tag: String) {
            cancelledTags.add(tag)
        }

        override fun prune() {
            pruned = true
        }
    }

    private class FakeRuntime : DownloadWorkRuntime {
        override val repository: OfflineDownloadRepository
            get() = error("not needed")
        override val transport: DownloadFileTransport = DownloadFileTransport { _, _, _ -> 0L }
        override val sessionOwnership: DownloadSessionOwnership =
            DownloadSessionOwnership { _, _ -> true }
    }
}
