package blue.mariner.mariner.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePreviewFormatterTest {
    @Test
    fun `webvtt preview parses cues strips tags and control characters`() {
        val vtt = "WEBVTT\n\n" +
            "00:00:01.000 --> 00:00:03.000\n<v Speaker>Hello &amp; welcome</v>\n\n" +
            "00:00:04.000 --> 00:00:06.000 align:start\nSecond\u0001 line\n"
        val formatted = SubtitlePreviewFormatter.format(vtt)
        assertEquals("Hello & welcome\n\nSecond line", formatted.text)
        assertFalse(formatted.truncated)
    }

    @Test
    fun `plain text fallback strips markup and blank controls`() {
        val formatted = SubtitlePreviewFormatter.format("  <b>Bold</b> text\u0000\n\n\n\nnext  ")
        assertEquals("Bold text\n\nnext", formatted.text)
        assertFalse(formatted.truncated)
    }

    @Test
    fun `empty or blank previews produce empty text`() {
        val formatted = SubtitlePreviewFormatter.format("  \n\t ")
        assertEquals("", formatted.text)
        assertFalse(formatted.truncated)
    }

    @Test
    fun `large previews are capped and flagged truncated`() {
        val raw = "line ".repeat(10_000)
        val formatted = SubtitlePreviewFormatter.format(raw)
        assertTrue(formatted.text.length <= SubtitlePreviewFormatter.MAX_OUTPUT_CHARS)
        assertTrue(formatted.text.isNotEmpty())
        assertTrue(formatted.truncated)
        val huge = "x".repeat(SubtitlePreviewFormatter.MAX_INPUT_CHARS + 10)
        assertTrue(SubtitlePreviewFormatter.format(huge).truncated)
    }
}
