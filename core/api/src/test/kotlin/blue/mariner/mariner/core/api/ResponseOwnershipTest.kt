package blue.mariner.mariner.core.api

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseOwnershipTest {
    @Test
    fun `artwork cancelled on return from IO closes the unread response without a result`() =
        cancelOnReturn("image/png", "image") { client, delivered ->
            client.fetchArtwork("/api/v1/items/item-1/images/poster")
            delivered()
        }

    @Test
    fun `SSE cancelled on return from IO closes the unread response without events`() =
        cancelOnReturn("text/event-stream", "data: hello\n\n") { client, delivered ->
            client.events().collect { delivered() }
        }

    private fun cancelOnReturn(
        contentType: String,
        body: String,
        request: suspend (MarinerApiClient, () -> Unit) -> Unit
    ) = runTest {
        val closed = AtomicBoolean()
        val bytesRead = AtomicLong()
        val callerSuspended = CountDownLatch(1)
        val responseQueued = CountDownLatch(1)
        val caller = StandardTestDispatcher(testScheduler)
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                caller.dispatch(context, block)
                if (callerSuspended.count == 0L) responseQueued.countDown()
            }
        }
        val http = trackingHttpClient(closed, bytesRead = bytesRead).newBuilder()
            .addInterceptor { chain ->
                // Force withContext to suspend even on a fast loopback connection.
                check(callerSuspended.await(10, TimeUnit.SECONDS))
                chain.proceed(chain.request())
            }
            .build()
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder().addHeader("Content-Type", contentType).body(body).build()
            )
            server.start()
            val client = authenticatedClient(server.url("/").toString(), http)
            var delivered = false
            val job = launch(dispatcher) { request(client) { delivered = true } }
            testScheduler.runCurrent()
            callerSuspended.countDown()
            // Leave the IO return queued until the caller has been cancelled.
            assertTrue("No IO return queued", responseQueued.await(10, TimeUnit.SECONDS))
            job.cancelAndJoin()

            assertTrue(job.isCancelled)
            assertTrue("Delivered after cancellation", !delivered)
            assertEquals(0L, bytesRead.get())
            assertTrue("Unread response body was not closed", closed.get())
        }
    }
}
