package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.ArtworkUrlRejection
import blue.mariner.mariner.core.api.MarinerError
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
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
class MarinerImageLoaderTest {
    @Test
    fun `decodes and caches by namespace path and rendition`() = runBlocking {
        val calls = AtomicInteger()
        val bytes = pngBytes(16, 16, Color.RED)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ ->
            calls.incrementAndGet()
            ArtworkFetchResult.Success(bytes, "image/png")
        }

        val first = loader.load("poster.png", MarinerImageRendition.Card)
        assertTrue(first is MarinerImageResult.Success)
        val firstImage = (first as MarinerImageResult.Success).image
        assertEquals(16, firstImage.width)
        assertEquals(16, firstImage.height)
        assertEquals(1, calls.get())

        val second = loader.load("poster.png", MarinerImageRendition.Card)
        assertSame(firstImage, (second as MarinerImageResult.Success).image)
        assertEquals(1, calls.get())
        assertSame(firstImage, loader.cachedImage("poster.png", MarinerImageRendition.Card))

        val backdrop = loader.load("poster.png", MarinerImageRendition.Backdrop)
        assertTrue(backdrop is MarinerImageResult.Success)
        assertEquals(2, calls.get())
    }

    @Test
    fun `namespace change clears cache cancels old loads and fences stale results`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val bytes = pngBytes(8, 8, Color.BLUE)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { path, _ ->
            if (path == "blocked") {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } catch (error: CancellationException) {
                    cancelled.complete(Unit)
                    throw error
                }
            } else {
                ArtworkFetchResult.Success(bytes, "image/png")
            }
        }

        val cached = loader.load("cached", MarinerImageRendition.Card)
        assertTrue(cached is MarinerImageResult.Success)
        assertNotNull(loader.cachedImage("cached"))

        val blocked = async { loader.load("blocked", MarinerImageRendition.Card) }
        withTimeout(5_000) { started.await() }
        loader.setNamespace("account-b")

        val oldResult = withTimeout(5_000) { blocked.await() }
        assertEquals(
            MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled),
            oldResult
        )
        withTimeout(5_000) { cancelled.await() }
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
        val first = async { loader.load("same.png") }
        val second = async { loader.load("same.png") }
        withTimeout(5_000) {
            while (calls.get() == 0) delay(2)
        }
        gate.complete(ArtworkFetchResult.Success(bytes, "image/png"))
        val one = withTimeout(5_000) { first.await() } as MarinerImageResult.Success
        val two = withTimeout(5_000) { second.await() } as MarinerImageResult.Success
        assertEquals(1, calls.get())
        assertSame(one.image, two.image)
    }

    @Test
    fun `bounded concurrency queues work beyond the active slot window`() = runBlocking {
        val current = AtomicInteger()
        val maxSeen = AtomicInteger()
        val entered = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val bytes = pngBytes(4, 4, Color.WHITE)
        val loader = MarinerImageLoader(maxConcurrentLoads = 2)
        loader.configure("account-a") { _, _ ->
            val now = current.incrementAndGet()
            maxSeen.accumulateAndGet(now) { left, right -> maxOf(left, right) }
            entered.incrementAndGet()
            try {
                release.await()
                ArtworkFetchResult.Success(bytes, "image/png")
            } finally {
                current.decrementAndGet()
            }
        }
        val jobs = (1..5).map { index -> async { loader.load("image-$index.png") } }
        withTimeout(5_000) {
            while (entered.get() < 2) delay(2)
        }
        delay(60)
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
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val bytes = pngBytes(4, 4, Color.BLACK)
        val loader = MarinerImageLoader(maxConcurrentLoads = 1)
        loader.configure("account-a") { path, _ ->
            if (path == "blocked") {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } catch (error: CancellationException) {
                    cancelled.complete(Unit)
                    throw error
                }
            } else {
                ArtworkFetchResult.Success(bytes, "image/png")
            }
        }
        val first = async { loader.load("blocked") }
        withTimeout(5_000) { started.await() }
        val second = async { loader.load("next") }
        delay(20)
        first.cancel()
        val firstOutcome = runCatching { withTimeout(5_000) { first.await() } }.exceptionOrNull()
        assertTrue(firstOutcome is CancellationException)
        withTimeout(5_000) { cancelled.await() }
        val secondResult = withTimeout(5_000) { second.await() }
        assertTrue(secondResult is MarinerImageResult.Success)
    }

    @Test
    fun `maps fetch failures empty malformed and oversized payloads to unavailable`() =
        runBlocking {
            val bytes = pngBytes(8, 8, Color.RED)
            val loader = MarinerImageLoader()
            loader.configure("account-a") { path, _ ->
                when (path) {
                    "missing" -> ArtworkFetchResult.Missing
                    "unsupported" -> ArtworkFetchResult.UnsupportedContentType
                    "large" -> ArtworkFetchResult.TooLarge
                    "unauthorized" -> ArtworkFetchResult.Unauthorized
                    "invalid" -> ArtworkFetchResult.Rejected(ArtworkUrlRejection.Malformed)
                    "failed" -> ArtworkFetchResult.Failed(
                        MarinerError.Network(IOException("offline"))
                    )
                    "empty" -> ArtworkFetchResult.Success(ByteArray(0), "image/png")
                    "garbage" -> ArtworkFetchResult.Success(ByteArray(32) { 7 }, "image/png")
                    else -> ArtworkFetchResult.Success(bytes, "image/png")
                }
            }
            assertEquals(
                MarinerImageUnavailableReason.Missing,
                unavailableReason(loader.load("missing"))
            )
            assertEquals(
                MarinerImageUnavailableReason.UnsupportedContentType,
                unavailableReason(loader.load("unsupported"))
            )
            assertEquals(
                MarinerImageUnavailableReason.TooLarge,
                unavailableReason(loader.load("large"))
            )
            assertEquals(
                MarinerImageUnavailableReason.Unauthorized,
                unavailableReason(loader.load("unauthorized"))
            )
            assertEquals(
                MarinerImageUnavailableReason.InvalidUrl,
                unavailableReason(loader.load("invalid"))
            )
            assertEquals(
                MarinerImageUnavailableReason.Failed,
                unavailableReason(loader.load("failed"))
            )
            assertEquals(
                MarinerImageUnavailableReason.Empty,
                unavailableReason(loader.load("empty"))
            )
            assertEquals(
                MarinerImageUnavailableReason.Malformed,
                unavailableReason(loader.load("garbage"))
            )

            val smallCap = MarinerImageLoader(maxSourceBytes = 16, maxDecodedPixels = 1_000)
            smallCap.configure("account-a") { _, _ ->
                ArtworkFetchResult.Success(bytes, "image/png")
            }
            assertEquals(
                MarinerImageUnavailableReason.TooLarge,
                unavailableReason(smallCap.load("too-big-source"))
            )

            val tinyPixels = MarinerImageLoader(maxDecodedPixels = 16)
            tinyPixels.configure("account-a") { _, _ ->
                ArtworkFetchResult.Success(pngBytes(8, 8, Color.RED), "image/png")
            }
            assertEquals(
                MarinerImageUnavailableReason.Malformed,
                unavailableReason(tinyPixels.load("too-many-pixels"))
            )
        }

    @Test
    fun `downscales to rendition max pixel and rejects blank or missing fetcher`() = runBlocking {
        val large = pngBytes(512, 256, Color.MAGENTA)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ -> ArtworkFetchResult.Success(large, "image/png") }

        val avatar = loader.load("avatar", MarinerImageRendition.Avatar)
        assertTrue(avatar is MarinerImageResult.Success)
        val avatarImage = (avatar as MarinerImageResult.Success).image
        assertEquals(256, avatarImage.width)
        assertEquals(128, avatarImage.height)

        val card = loader.load("card", MarinerImageRendition.Card)
        assertTrue(card is MarinerImageResult.Success)
        assertEquals(512, (card as MarinerImageResult.Success).image.width)

        assertEquals(
            MarinerImageUnavailableReason.Missing,
            unavailableReason(loader.load("   "))
        )
        val unconfigured = MarinerImageLoader()
        assertEquals(
            MarinerImageUnavailableReason.NoFetcher,
            unavailableReason(unconfigured.load("poster.png"))
        )
    }

    @Test
    fun `cache evicts least recently used entries over its byte limit`() = runBlocking {
        val calls = AtomicInteger()
        val bytes = pngBytes(8, 8, Color.CYAN)
        val loader = MarinerImageLoader(cacheByteLimit = 300L)
        loader.configure("account-a") { _, _ ->
            calls.incrementAndGet()
            ArtworkFetchResult.Success(bytes, "image/png")
        }
        assertTrue(loader.load("one") is MarinerImageResult.Success)
        assertEquals(1, calls.get())
        assertTrue(loader.load("two") is MarinerImageResult.Success)
        assertEquals(2, calls.get())
        assertNull(loader.cachedImage("one"))
        assertNotNull(loader.cachedImage("two"))
        assertTrue(loader.load("one") is MarinerImageResult.Success)
        assertEquals(3, calls.get())
    }

    private fun unavailableReason(result: MarinerImageResult): MarinerImageUnavailableReason =
        (result as MarinerImageResult.Unavailable).reason

    private fun pngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }
}
