package blue.mariner.mariner.core.playback

import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.webvtt.WebvttParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackOffsetSubtitleParserTest {
    private val vtt = """
        WEBVTT

        00:00:10.000 --> 00:00:12.000
        Hello
    """.trimIndent()

    private fun parse(offsetSeconds: Double): List<CuesWithTiming> {
        val parser = PlaybackOffsetSubtitleParser(WebvttParser(), offsetSeconds)
        val results = mutableListOf<CuesWithTiming>()
        parser.parse(
            vtt.toByteArray(Charsets.UTF_8),
            SubtitleParser.OutputOptions.allCues()
        ) { cues ->
            results.add(cues)
        }
        return results
    }

    @Test
    fun `zero content offset leaves cue timing unchanged`() {
        val results = parse(0.0)

        assertEquals(1, results.size)
        assertEquals(10_000_000L, results.single().startTimeUs)
        assertEquals(2_000_000L, results.single().durationUs)
    }

    @Test
    fun `non zero content offset shifts cue times to session relative time`() {
        val shifted = parse(5.0).single()

        assertEquals(5_000_000L, shifted.startTimeUs)
        assertEquals(2_000_000L, shifted.durationUs)
        assertEquals("Hello", shifted.cues.single().text.toString())
    }

    @Test
    fun `cue spanning the content anchor clamps to session start`() {
        val spanning = parse(11.0).single()

        assertEquals(0L, spanning.startTimeUs)
        assertEquals(1_000_000L, spanning.durationUs)
    }

    @Test
    fun `cues ending before the content anchor are dropped`() {
        assertTrue(parse(12.0).isEmpty())
        assertTrue(parse(20.0).isEmpty())
    }
}
