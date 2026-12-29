package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerImageDecoderTest {
    @Test
    fun `all exif orientation values transform decoded pixels`() {
        val jpeg = jpegBytes(quadrantSource(40, 20))
        val expectedOrder = mapOf(
            1 to listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW),
            2 to listOf(Color.GREEN, Color.RED, Color.YELLOW, Color.BLUE),
            3 to listOf(Color.YELLOW, Color.BLUE, Color.GREEN, Color.RED),
            4 to listOf(Color.BLUE, Color.YELLOW, Color.RED, Color.GREEN),
            5 to listOf(Color.RED, Color.BLUE, Color.GREEN, Color.YELLOW),
            6 to listOf(Color.BLUE, Color.RED, Color.YELLOW, Color.GREEN),
            7 to listOf(Color.YELLOW, Color.GREEN, Color.BLUE, Color.RED),
            8 to listOf(Color.GREEN, Color.YELLOW, Color.RED, Color.BLUE)
        )

        for ((orientation, expectedCorners) in expectedOrder) {
            val decoded = requireNotNull(
                MarinerImageDecoder.decode(
                    bytes = jpegWithOrientation(jpeg, orientation),
                    maxPixelSize = 100,
                    maxDecodedPixels = 1_000_000L
                )
            )
            val expectedWidth = if (orientation in 5..8) 20 else 40
            val expectedHeight = if (orientation in 5..8) 40 else 20
            assertEquals(expectedWidth, decoded.width)
            assertEquals(expectedHeight, decoded.height)
            val corners = listOf(
                decoded.getPixel(expectedWidth / 4, expectedHeight / 4),
                decoded.getPixel(expectedWidth * 3 / 4, expectedHeight / 4),
                decoded.getPixel(expectedWidth / 4, expectedHeight * 3 / 4),
                decoded.getPixel(expectedWidth * 3 / 4, expectedHeight * 3 / 4)
            )
            corners.zip(expectedCorners).forEachIndexed { index, (actual, expected) ->
                assertColorMatches(
                    expected = expected,
                    actual = actual,
                    message = "orientation $orientation corner $index"
                )
            }
        }
    }

    @Test
    fun `malformed and unknown exif metadata falls back to unrotated decode`() {
        val source = Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.GREEN)
        val jpeg = jpegBytes(source)
        val malformed = malformedExif(jpeg)
        val malformedDecoded = requireNotNull(
            MarinerImageDecoder.decode(malformed, 100, 1_000_000L)
        )
        assertEquals(6, malformedDecoded.width)
        assertEquals(4, malformedDecoded.height)
        assertColorMatches(
            Color.GREEN,
            malformedDecoded.getPixel(3, 2),
            "malformed exif"
        )

        val truncated = byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE1.toByte(),
            0x00,
            0x0C,
            'E'.code.toByte(),
            'x'.code.toByte(),
            'i'.code.toByte(),
            'f'.code.toByte(),
            0x00,
            0x00,
            'I'.code.toByte(),
            'I'.code.toByte(),
            0x2A,
            0x00
        ) + jpeg.drop(2)
        val truncatedDecoded = requireNotNull(
            MarinerImageDecoder.decode(truncated, 100, 1_000_000L)
        )
        assertEquals(6, truncatedDecoded.width)
        assertEquals(4, truncatedDecoded.height)

        val unknownOrientation = requireNotNull(
            MarinerImageDecoder.decode(
                bytes = jpegWithOrientation(jpeg, 99),
                maxPixelSize = 100,
                maxDecodedPixels = 1_000_000L
            )
        )
        assertEquals(6, unknownOrientation.width)
        assertEquals(4, unknownOrientation.height)
    }

    @Test
    fun `sampling preserves resolution just above each cap and across power of two boundaries`() {
        for (rendition in MarinerImageRendition.entries) {
            val cap = rendition.maxPixelSize
            for (width in listOf(cap + 1, cap * 2 - 1, cap * 2, cap * 4 - 1)) {
                val source = Bitmap.createBitmap(width, 32, Bitmap.Config.ARGB_8888)
                val decoded = requireNotNull(
                    MarinerImageDecoder.decode(jpegBytes(source), cap, 1_000_000L)
                )
                assertEquals("width=$width cap=$cap", cap, decoded.width)
            }
        }
    }

    @Test
    fun `sample size bounds long thin intermediates without undersampling`() {
        for (rendition in MarinerImageRendition.entries) {
            val cap = rendition.maxPixelSize
            for (side in listOf(cap, cap + 1, 4096, 7679, 8000, 64_000_000)) {
                val sample = MarinerImageDecoder.sampleSize(side, 1, cap)
                assertEquals(1, Integer.bitCount(sample))
                assertTrue(side / sample >= cap)
                assertTrue(side / sample < 2 * cap)
            }
        }
    }

    @Test
    fun `budget uses rounded dimensions and preserves detail where it fits`() {
        val cap = MarinerImageRendition.Backdrop.maxPixelSize
        assertEquals(1, MarinerImageDecoder.sampleSize(801, 801, 800))
        assertEquals(1, MarinerImageDecoder.sampleSize(2048, 2048, cap))
        assertEquals(2, MarinerImageDecoder.sampleSize(2049, 2048, cap))
        assertEquals(2, MarinerImageDecoder.sampleSize(4096, 4096, cap))
        // The source is below 4096 squared, but ceil(4097/2) * ceil(4095/2) exceeds the cap.
        assertEquals(4, MarinerImageDecoder.sampleSize(4097, 4095, cap))
        assertEquals(4, MarinerImageDecoder.sampleSize(4095, 4097, cap))
        assertEquals(4, MarinerImageDecoder.sampleSize(8000, 8000, cap))
        assertEquals(1, MarinerImageDecoder.sampleSize(2560, 1440, cap))
        assertEquals(2, MarinerImageDecoder.sampleSize(3200, 1800, cap))
        assertEquals(2, MarinerImageDecoder.sampleSize(3840, 2160, cap))
    }

    @Test
    fun `square backdrops reduce resolution only above the intermediate budget`() {
        val cap = MarinerImageRendition.Backdrop.maxPixelSize
        val limit = MarinerImageLoader.DEFAULT_MAX_DECODED_PIXELS
        val atLimit = requireNotNull(MarinerImageDecoder.decode(pngBytes(2048, 2048), cap, limit))
        assertEquals(1920, atLimit.width)
        assertEquals(1920, atLimit.height)
        val over = requireNotNull(MarinerImageDecoder.decode(pngBytes(2050, 2048), cap, limit))
        assertEquals(1025, over.width)
        assertEquals(1024, over.height)
    }

    @Test
    fun `wide backdrops retain full HD resolution from standard sources`() {
        for (width in listOf(1920, 2560, 3840)) {
            val bytes = pngBytes(width, width * 9 / 16)
            val decoded = requireNotNull(
                MarinerImageDecoder.decode(
                    bytes,
                    MarinerImageRendition.Backdrop.maxPixelSize,
                    MarinerImageLoader.DEFAULT_MAX_DECODED_PIXELS
                )
            )
            assertEquals("source $width", 1920, decoded.width)
            assertEquals("source $width", 1080, decoded.height)
        }
    }

    @Test
    fun `EXIF rotation preserves the smaller budget fallback without upscaling`() {
        val source = Bitmap.createBitmap(2304, 2048, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.BLUE)
        val jpeg = jpegWithOrientation(jpegBytes(source), 6)
        val decoded = requireNotNull(
            MarinerImageDecoder.decode(jpeg, 1920, MarinerImageLoader.DEFAULT_MAX_DECODED_PIXELS)
        )
        assertEquals(1024, decoded.width)
        assertEquals(1152, decoded.height)
        assertColorMatches(Color.BLUE, decoded.getPixel(512, 576), "rotated fallback")
    }

    @Test
    fun `large and extreme sources stay bounded without flattening the short side`() {
        val large = pngBytes(4096, 2048)
        val pixels = 4096L * 2048L
        assertNull(MarinerImageDecoder.decode(large, 800, pixels - 1))
        val card = requireNotNull(MarinerImageDecoder.decode(large, 800, pixels))
        assertEquals(800, card.width)
        assertEquals(400, card.height)
        for ((width, height) in listOf(8192 to 1, 1 to 8192)) {
            val decoded = requireNotNull(
                MarinerImageDecoder.decode(pngBytes(width, height), 256, 8192)
            )
            assertEquals(minOf(256, width), decoded.width)
            assertEquals(minOf(256, height), decoded.height)
        }
    }

    @Test
    fun `rotated sampled JPEG retains its capped size and corner colors`() {
        val jpeg = jpegWithOrientation(jpegBytes(quadrantSource(300, 150)), 6)
        val decoded = requireNotNull(MarinerImageDecoder.decode(jpeg, 100, 45_000))
        assertEquals(50, decoded.width)
        assertEquals(100, decoded.height)
        assertColorMatches(Color.BLUE, decoded.getPixel(12, 25), "rotated upper left")
        assertColorMatches(Color.GREEN, decoded.getPixel(37, 75), "rotated lower right")
    }

    @Test
    fun `bounded decode rejects invalid payloads and caps dimensions`() {
        assertNull(MarinerImageDecoder.decode(ByteArray(0), 100, 1_000_000L))
        assertNull(MarinerImageDecoder.decode(ByteArray(32) { 7 }, 100, 1_000_000L))

        val jpeg = jpegBytes(quadrantSource(64, 32))
        assertNull(MarinerImageDecoder.decode(jpeg, 0, 1_000_000L))
        assertNull(MarinerImageDecoder.decode(jpeg, 100, 64L * 32L - 1L))

        val capped = requireNotNull(MarinerImageDecoder.decode(jpeg, 24, 1_000_000L))
        assertEquals(24, capped.width)
        assertEquals(12, capped.height)

        val uncapped = requireNotNull(MarinerImageDecoder.decode(jpeg, 100, 1_000_000L))
        assertEquals(64, uncapped.width)
        assertEquals(32, uncapped.height)
    }

    private fun quadrantSource(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val top = y < height / 2
                val left = x < width / 2
                val color = when {
                    left && top -> Color.RED
                    !left && top -> Color.GREEN
                    left && !top -> Color.BLUE
                    else -> Color.YELLOW
                }
                bitmap.setPixel(x, y, color)
            }
        }
        return bitmap
    }

    private fun assertColorMatches(expected: Int, actual: Int, message: String) {
        val red = Color.red(actual)
        val green = Color.green(actual)
        val blue = Color.blue(actual)
        val matches = when (expected) {
            Color.RED -> red > 180 && green < 80 && blue < 80
            Color.GREEN -> green > 180 && red < 80 && blue < 80
            Color.BLUE -> blue > 180 && red < 80 && green < 80
            Color.YELLOW -> red > 180 && green > 180 && blue < 80
            else -> false
        }
        val description = "$message expected ${colorName(expected)} " +
            "but was ($red, $green, $blue)"
        assertTrue(description, matches)
    }

    private fun colorName(color: Int): String = when (color) {
        Color.RED -> "red"
        Color.GREEN -> "green"
        Color.BLUE -> "blue"
        Color.YELLOW -> "yellow"
        else -> color.toString()
    }
}
