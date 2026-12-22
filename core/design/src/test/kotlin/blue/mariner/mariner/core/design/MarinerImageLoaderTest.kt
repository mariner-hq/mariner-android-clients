package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.ArtworkUrlRejection
import blue.mariner.mariner.core.api.MarinerError
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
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

    @Test
    fun `non power of two sources downscale to the exact rendition cap preserving aspect`() =
        runBlocking {
            val loader = MarinerImageLoader()
            loader.configure("account-a") { path, _ ->
                val bytes = when (path) {
                    "wide" -> pngBytes(2048, 512, Color.CYAN)
                    "card" -> pngBytes(2000, 1000, Color.MAGENTA)
                    else -> pngBytes(8, 8, Color.RED)
                }
                ArtworkFetchResult.Success(bytes, "image/png")
            }

            val card = loader.load("card", MarinerImageRendition.Card)
            assertTrue(card is MarinerImageResult.Success)
            val cardImage = (card as MarinerImageResult.Success).image
            assertEquals(800, cardImage.width)
            assertEquals(400, cardImage.height)

            val avatar = loader.load("wide", MarinerImageRendition.Avatar)
            assertTrue(avatar is MarinerImageResult.Success)
            val avatarImage = (avatar as MarinerImageResult.Success).image
            assertEquals(256, avatarImage.width)
            assertEquals(64, avatarImage.height)
            assertTrue(maxOf(cardImage.width, cardImage.height) <= 800)
            assertTrue(maxOf(avatarImage.width, avatarImage.height) <= 256)
        }

    @Test
    fun `jpeg exif orientation rotates and flips decoded pixels before caching`() = runBlocking {
        val source = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        for (y in 0 until 10) {
            for (x in 0 until 20) {
                source.setPixel(x, y, if (x < 10) Color.RED else Color.BLUE)
            }
        }
        val output = ByteArrayOutputStream()
        assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 100, output))
        val jpeg = output.toByteArray()
        val loader = MarinerImageLoader()
        loader.configure("account-a") { path, _ ->
            val oriented = when (path) {
                "rotate90" -> jpegWithOrientation(jpeg, 6)
                "rotate270" -> jpegWithOrientation(jpeg, 8)
                else -> jpeg
            }
            ArtworkFetchResult.Success(oriented, "image/jpeg")
        }

        val rotate90 = loader.load("rotate90", MarinerImageRendition.Avatar)
        assertTrue(rotate90 is MarinerImageResult.Success)
        val rotated = (rotate90 as MarinerImageResult.Success).image
        assertEquals(10, rotated.width)
        assertEquals(20, rotated.height)
        val rotatedBitmap = rotated.asAndroidBitmap()
        assertTrue(
            "top-left should be red",
            Color.red(rotatedBitmap.getPixel(5, 2)) >
                Color.blue(rotatedBitmap.getPixel(5, 2)) + 40
        )
        assertTrue(
            "bottom should be blue",
            Color.blue(rotatedBitmap.getPixel(5, 17)) >
                Color.red(rotatedBitmap.getPixel(5, 17)) + 40
        )

        val rotate270 = loader.load("rotate270", MarinerImageRendition.Avatar)
        assertTrue(rotate270 is MarinerImageResult.Success)
        val rotated270 = (rotate270 as MarinerImageResult.Success).image
        assertEquals(10, rotated270.width)
        assertEquals(20, rotated270.height)
        val rotated270Bitmap = rotated270.asAndroidBitmap()
        assertTrue(
            "top should be blue",
            Color.blue(rotated270Bitmap.getPixel(5, 2)) >
                Color.red(rotated270Bitmap.getPixel(5, 2)) + 40
        )
        assertTrue(
            "bottom should be red",
            Color.red(rotated270Bitmap.getPixel(5, 17)) >
                Color.blue(rotated270Bitmap.getPixel(5, 17)) + 40
        )

        val plain = loader.load("plain", MarinerImageRendition.Avatar)
        assertTrue(plain is MarinerImageResult.Success)
        val plainImage = (plain as MarinerImageResult.Success).image
        assertEquals(20, plainImage.width)
        assertEquals(10, plainImage.height)

        val malformed = loader.load("malformed", MarinerImageRendition.Avatar)
        assertTrue(malformed is MarinerImageResult.Success)
    }

    @Test
    fun `malformed exif metadata is ignored safely`() = runBlocking {
        val source = Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.GREEN)
        val output = ByteArrayOutputStream()
        assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 100, output))
        val jpeg = output.toByteArray()
        val malformed = byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE1.toByte(),
            0x00,
            0x08,
            0x00,
            0x01,
            0x02,
            0x03
        ) + jpeg.drop(2)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ ->
            ArtworkFetchResult.Success(malformed, "image/jpeg")
        }
        val result = loader.load("malformed.jpegs", MarinerImageRendition.Avatar)
        assertTrue(result is MarinerImageResult.Success)
        assertEquals(6, (result as MarinerImageResult.Success).image.width)
        assertEquals(4, result.image.height)
    }

    @Test
    fun `transient failures retry with bounded backoff and retry after floor`() = runBlocking {
        val calls = AtomicInteger()
        val delays = CopyOnWriteArrayList<Long>()
        val bytes = pngBytes(8, 8, Color.BLUE)
        val loader = MarinerImageLoader(
            maxTransientAttempts = 3,
            retryBaseDelayMillis = 10L,
            maxRetryDelayMillis = 10_000L,
            retryDelay = { delays += it }
        )
        loader.configure("account-a") { _, _ ->
            when (calls.incrementAndGet()) {
                1 -> ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
                2 -> ArtworkFetchResult.Failed(
                    MarinerError.Server(503, retryAfterSeconds = 1)
                )
                else -> ArtworkFetchResult.Success(bytes, "image/png")
            }
        }
        val recovered = loader.load("recover.png")
        assertTrue(recovered is MarinerImageResult.Success)
        assertEquals(3, calls.get())
        assertEquals(listOf(10L, 1_000L), delays.toList())

        val exhaustedCalls = AtomicInteger()
        val exhausted = MarinerImageLoader(
            maxTransientAttempts = 2,
            retryBaseDelayMillis = 5L,
            maxRetryDelayMillis = 100L,
            retryDelay = {}
        )
        exhausted.configure("account-a") { _, _ ->
            exhaustedCalls.incrementAndGet()
            ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
        }
        val failed = exhausted.load("fail.png")
        assertEquals(
            MarinerImageUnavailableReason.Failed,
            unavailableReason(failed)
        )
        assertEquals(2, exhaustedCalls.get())

        val terminalCalls = AtomicInteger()
        val terminal = MarinerImageLoader(maxTransientAttempts = 3, retryDelay = {})
        terminal.configure("account-a") { path, _ ->
            terminalCalls.incrementAndGet()
            if (path == "unauthorized") {
                ArtworkFetchResult.Unauthorized
            } else {
                ArtworkFetchResult.Missing
            }
        }
        assertEquals(
            MarinerImageUnavailableReason.Unauthorized,
            unavailableReason(terminal.load("unauthorized"))
        )
        assertEquals(
            MarinerImageUnavailableReason.Missing,
            unavailableReason(terminal.load("missing"))
        )
        assertEquals(2, terminalCalls.get())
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

    private fun jpegWithOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
        val app1 = byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE1.toByte(),
            0x00,
            0x22,
            'E'.code.toByte(),
            'x'.code.toByte(),
            'i'.code.toByte(),
            'f'.code.toByte(),
            0x00,
            0x00,
            'I'.code.toByte(),
            'I'.code.toByte(),
            0x2A,
            0x00,
            0x08,
            0x00,
            0x00,
            0x00,
            0x01,
            0x00,
            0x12,
            0x01,
            0x03,
            0x00,
            0x01,
            0x00,
            0x00,
            0x00,
            orientation.toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
            0x00,
            0x00,
            0x00
        )
        return app1 + jpeg.drop(2)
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
