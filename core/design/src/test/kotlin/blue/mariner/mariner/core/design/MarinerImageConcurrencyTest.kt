package blue.mariner.mariner.core.design

import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import blue.mariner.mariner.core.api.ArtworkFetchResult
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerImageConcurrencyTest {
    @Test
    fun `completed artwork cannot cross sign out while its waiter is suspended`() = runBlocking {
        val loader = MarinerImageLoader()
        val bytes = pngBytes(8, 8, Color.RED)
        val gate = CompletableDeferred<ArtworkFetchResult>()
        loader.configure("account-a") { _, _ -> gate.await() }
        val resume = CompletableDeferred<Runnable>()
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                resume.complete(block)
            }
        }
        val delayed = async(dispatcher, start = CoroutineStart.UNDISPATCHED) {
            loader.load("poster")
        }
        gate.complete(ArtworkFetchResult.Success(bytes, "image/png"))
        val continuation = withTimeout(5_000) { resume.await() }
        try {
            assertNotNull(loader.cachedImage("poster"))
            loader.configure(null, null)
            loader.configure("account-a") { _, _ -> ArtworkFetchResult.Missing }
        } finally {
            continuation.run()
        }
        assertEquals(
            MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled),
            delayed.await()
        )
        assertNull(loader.cachedImage("poster"))
    }

    @Test
    fun `a cancelled waiter can switch accounts without rolling back published namespace`() =
        runBlocking {
            val loader = MarinerImageLoader()
            loader.configure("first") { _, _ -> awaitCancellation() }
            val waiter = async(Dispatchers.Unconfined) {
                val result = loader.load("poster")
                loader.configure("last") { _, _ -> ArtworkFetchResult.Missing }
                result
            }
            loader.configure("middle") { _, _ -> ArtworkFetchResult.Unauthorized }
            assertEquals(MarinerImageUnavailableReason.Cancelled, unavailableReason(waiter.await()))
            assertEquals("last", loader.namespace)
            assertEquals(
                MarinerImageUnavailableReason.Missing,
                unavailableReason(loader.load("poster"))
            )
        }

    @Test
    fun `namespace change clears cache cancels old loads and fences stale results`() = runBlocking {
        val fetcher = BlockingFetcher(pngBytes(8, 8, Color.BLUE))
        val loader = MarinerImageLoader()
        loader.configure("account-a", fetcher)

        val cached = loader.load("cached", MarinerImageRendition.Card)
        assertTrue(cached is MarinerImageResult.Success)
        assertNotNull(loader.cachedImage("cached"))

        val blocked = async { loader.load("blocked", MarinerImageRendition.Card) }
        withTimeout(5_000) { fetcher.started.await() }
        loader.setNamespace("account-b")

        val oldResult = withTimeout(5_000) { blocked.await() }
        assertEquals(
            MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled),
            oldResult
        )
        withTimeout(5_000) { fetcher.cancelled.await() }
        assertNull(loader.cachedImage("cached"))
        assertEquals("account-b", loader.namespace)

        val fresh = loader.load("fresh", MarinerImageRendition.Card)
        assertTrue(fresh is MarinerImageResult.Success)
        assertNotNull(loader.cachedImage("fresh"))
    }

    @Test
    fun `concurrent requests deduplicate waiters and share one fetch`() = runBlocking {
        val gate = CompletableDeferred<ArtworkFetchResult>()
        val calls = AtomicInteger()
        val bytes = pngBytes(8, 8, Color.GREEN)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ ->
            calls.incrementAndGet()
            gate.await()
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { loader.load("same.png") }
        val second = async(start = CoroutineStart.UNDISPATCHED) { loader.load("same.png") }
        gate.complete(ArtworkFetchResult.Success(bytes, "image/png"))
        val one = withTimeout(5_000) { first.await() } as MarinerImageResult.Success
        val two = withTimeout(5_000) { second.await() } as MarinerImageResult.Success
        assertEquals(1, calls.get())
        assertSame(one.image, two.image)
    }

    @Test
    fun `one cancelled waiter leaves the trimmed request running for its peer`() = runBlocking {
        val loader = MarinerImageLoader(maxConcurrentLoads = 1, cacheByteLimit = 0)
        val gate = CompletableDeferred<ArtworkFetchResult>()
        val paths = CopyOnWriteArrayList<String>()
        loader.configure("account-a") { path, _ ->
            paths += path
            gate.await()
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { loader.load(" poster ") }
        val second = async(start = CoroutineStart.UNDISPATCHED) { loader.load("poster") }
        val queued = async(start = CoroutineStart.UNDISPATCHED) { loader.load("skip") }
        first.cancelAndJoin()
        queued.cancelAndJoin()
        gate.complete(ArtworkFetchResult.Success(pngBytes(8, 8), "image/png"))
        withTimeout(5_000) {
            assertTrue(second.await() is MarinerImageResult.Success)
            assertTrue(loader.load("next") is MarinerImageResult.Success)
        }
        assertEquals(listOf("poster", "next"), paths.toList())
        assertNull(loader.cachedImage("poster"))
    }

    @Test
    fun `account switch drops queued artwork and rejects stale lookups on the new fetcher`() =
        runBlocking {
            val loader = MarinerImageLoader(maxConcurrentLoads = 1)
            val started = CompletableDeferred<Unit>()
            val paths = CopyOnWriteArrayList<String>()
            loader.configure("first") { path, _ ->
                paths += path
                started.complete(Unit)
                awaitCancellation()
            }
            val session = loader.session
            val active = async(start = CoroutineStart.UNDISPATCHED) { loader.load("blocked") }
            withTimeout(5_000) { started.await() }
            val queued = async(start = CoroutineStart.UNDISPATCHED) { loader.load("poster") }
            val bytes = pngBytes(8, 8, Color.BLUE)
            loader.configure("second") { path, _ ->
                paths += "second/$path"
                ArtworkFetchResult.Success(bytes, "image/png")
            }
            withTimeout(5_000) {
                for (waiter in listOf(active, queued)) {
                    assertEquals(
                        MarinerImageUnavailableReason.Cancelled,
                        unavailableReason(waiter.await())
                    )
                }
                val card = MarinerImageRendition.Card
                val stale = loader.load("old", card, session)
                assertEquals(MarinerImageUnavailableReason.Cancelled, unavailableReason(stale))
                assertTrue(loader.load("poster") is MarinerImageResult.Success)
                assertNotNull(loader.cachedImage("poster"))
                assertNull(loader.cachedImage("poster", card, session))
            }
            assertEquals(listOf("blocked", "second/poster"), paths.toList())
        }

    @Test
    fun `four fetches can overlap while budgeted backdrops and cards decode`() = runBlocking {
        val loader = MarinerImageLoader()
        val bytes = pngBytes(2304, 2304)
        val entered = AtomicInteger()
        val allFetching = CompletableDeferred<Unit>()
        loader.configure("account-a") { _, _ ->
            if (entered.incrementAndGet() == 4) allFetching.complete(Unit)
            allFetching.await()
            ArtworkFetchResult.Success(bytes, "image/png")
        }
        val requests = listOf(
            MarinerImageRendition.Backdrop to 1152,
            MarinerImageRendition.Card to 800,
            MarinerImageRendition.Backdrop to 1152,
            MarinerImageRendition.Card to 800
        )
        withTimeout(10_000) {
            val jobs = requests.mapIndexed { index, (rendition, _) ->
                async { loader.load("art-$index", rendition) }
            }
            jobs.forEachIndexed { index, job ->
                val (rendition, expectedSide) = requests[index]
                val image = (job.await() as MarinerImageResult.Success).image
                assertEquals(expectedSide, image.width)
                assertEquals(expectedSide, image.height)
                assertSame(image, loader.cachedImage("art-$index", rendition))
            }
        }
    }

    @Test
    fun `bounded concurrency queues work beyond the active slot window`() = runBlocking {
        val current = AtomicInteger()
        val maxSeen = AtomicInteger()
        val entered = AtomicInteger()
        val full = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val bytes = pngBytes(4, 4, Color.WHITE)
        val loader = MarinerImageLoader(maxConcurrentLoads = 2)
        loader.configure("account-a") { _, _ ->
            val now = current.incrementAndGet()
            maxSeen.accumulateAndGet(now) { left, right -> maxOf(left, right) }
            if (entered.incrementAndGet() == 2) full.complete(Unit)
            try {
                release.await()
                ArtworkFetchResult.Success(bytes, "image/png")
            } finally {
                current.decrementAndGet()
            }
        }
        val jobs = (1..5).map { index ->
            async(start = CoroutineStart.UNDISPATCHED) { loader.load("image-$index.png") }
        }
        withTimeout(5_000) { full.await() }
        assertEquals(2, entered.get())
        assertEquals(2, maxSeen.get())
        release.complete(Unit)
        jobs.forEach { job ->
            assertTrue(withTimeout(5_000) { job.await() } is MarinerImageResult.Success)
        }
        assertEquals(2, maxSeen.get())
    }

    @Test
    fun `cancelling the last waiter cancels fetch and pumps the next queued load`() = runBlocking {
        val fetcher = BlockingFetcher(pngBytes(4, 4, Color.BLACK))
        val loader = MarinerImageLoader(maxConcurrentLoads = 1)
        loader.configure("account-a", fetcher)
        val first = async { loader.load("blocked") }
        withTimeout(5_000) { fetcher.started.await() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { loader.load("next") }
        first.cancel()
        val firstOutcome = runCatching { withTimeout(5_000) { first.await() } }.exceptionOrNull()
        assertTrue(firstOutcome is CancellationException)
        withTimeout(5_000) { fetcher.cancelled.await() }
        val secondResult = withTimeout(5_000) { second.await() }
        assertTrue(secondResult is MarinerImageResult.Success)
    }

    @Test
    fun `atomic configure cancels stale namespace work and clears sign out state`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val loader = MarinerImageLoader()
        val callsA = AtomicInteger()
        val callsB = AtomicInteger()
        val bytesA = pngBytes(4, 4, Color.RED)
        val bytesB = pngBytes(4, 4, Color.BLUE)
        loader.configure("account-a") { _, _ ->
            callsA.incrementAndGet()
            started.complete(Unit)
            gate.await()
            ArtworkFetchResult.Success(bytesA, "image/png")
        }
        val pending = async { loader.load("same.png") }
        withTimeout(5_000) { started.await() }

        loader.configure("account-b") { _, _ ->
            callsB.incrementAndGet()
            ArtworkFetchResult.Success(bytesB, "image/png")
        }
        val stale = withTimeout(5_000) { pending.await() }
        assertEquals(
            MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled),
            stale
        )
        val fresh = loader.load("same.png")
        assertTrue(fresh is MarinerImageResult.Success)
        assertEquals(1, callsB.get())
        assertEquals("account-b", loader.namespace)
        gate.complete(Unit)

        loader.configure(null, null)
        assertNull(loader.namespace)
        val unavailable = loader.load("same.png")
        assertEquals(
            MarinerImageUnavailableReason.NoFetcher,
            unavailableReason(unavailable)
        )
        assertEquals(1, callsB.get())
    }

    @Test
    fun `concurrent configure and load never exposes a mismatched fetcher and namespace`() =
        runBlocking {
            val loader = MarinerImageLoader(maxConcurrentLoads = 2)
            val red = pngBytes(8, 8, Color.RED)
            val blue = pngBytes(8, 8, Color.BLUE)
            val fetcherA = MarinerImageFetcher { _, _ ->
                ArtworkFetchResult.Success(red, "image/png")
            }
            val fetcherB = MarinerImageFetcher { _, _ ->
                ArtworkFetchResult.Success(blue, "image/png")
            }
            val toggle = async {
                repeat(40) { index ->
                    if (index % 2 == 0) {
                        loader.configure("account-a", fetcherA)
                    } else {
                        loader.configure("account-b", fetcherB)
                    }
                    kotlinx.coroutines.yield()
                }
            }
            val loads = (0 until 40).map { index ->
                async {
                    when (val result = loader.load("shared-$index.png")) {
                        is MarinerImageResult.Success -> {
                            val bitmap = result.image.asAndroidBitmap()
                            val pixel = bitmap.getPixel(0, 0)
                            assertTrue(Color.red(pixel) > 100 || Color.blue(pixel) > 100)
                        }
                        is MarinerImageResult.Unavailable -> assertEquals(
                            MarinerImageUnavailableReason.Cancelled,
                            result.reason
                        )
                    }
                }
            }
            withTimeout(5_000) { toggle.await() }
            loads.forEach { job -> withTimeout(5_000) { job.await() } }
            loader.configure("final", fetcherB)
            val finalResult = withTimeout(5_000) { loader.load("shared-final.png") }
            assertTrue(finalResult is MarinerImageResult.Success)
            assertEquals("final", loader.namespace)
            assertNotNull(loader.cachedImage("shared-final.png"))
        }

    private class BlockingFetcher(private val bytes: ByteArray) : MarinerImageFetcher {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()

        override suspend fun fetch(pathOrUrl: String, maxBytes: Long): ArtworkFetchResult {
            if (pathOrUrl != "blocked") return ArtworkFetchResult.Success(bytes, "image/png")
            started.complete(Unit)
            try {
                awaitCancellation()
            } catch (error: CancellationException) {
                cancelled.complete(Unit)
                throw error
            }
        }
    }
}
