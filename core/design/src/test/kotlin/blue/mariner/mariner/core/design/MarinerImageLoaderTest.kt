package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.ArtworkUrlRejection
import blue.mariner.mariner.core.api.MarinerError
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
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
            val expected = mapOf(
                "missing" to MarinerImageUnavailableReason.Missing,
                "unsupported" to MarinerImageUnavailableReason.UnsupportedContentType,
                "large" to MarinerImageUnavailableReason.TooLarge,
                "unauthorized" to MarinerImageUnavailableReason.Unauthorized,
                "invalid" to MarinerImageUnavailableReason.InvalidUrl,
                "failed" to MarinerImageUnavailableReason.Failed,
                "empty" to MarinerImageUnavailableReason.Empty,
                "garbage" to MarinerImageUnavailableReason.Malformed
            )
            for ((path, reason) in expected) {
                assertEquals(path, reason, unavailableReason(loader.load(path)))
            }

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
    fun `full detail card above the byte budget leaves a cached avatar intact`() = runBlocking {
        val bytes = pngBytes(900, 450)
        val loader = MarinerImageLoader(cacheByteLimit = 256L * 128 * 4)
        loader.configure("account-a") { _, _ -> ArtworkFetchResult.Success(bytes, "image/png") }
        val avatar = loader.load("art", MarinerImageRendition.Avatar) as MarinerImageResult.Success
        val card = loader.load("art", MarinerImageRendition.Card) as MarinerImageResult.Success
        assertEquals(800, card.image.width)
        assertEquals(400, card.image.height)
        assertNull(loader.cachedImage("art", MarinerImageRendition.Card))
        assertSame(avatar.image, loader.cachedImage("art", MarinerImageRendition.Avatar))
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
        val jpeg = jpegBytes(source)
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
        val jpeg = jpegBytes(source)
        val malformed = malformedExif(jpeg)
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
}
