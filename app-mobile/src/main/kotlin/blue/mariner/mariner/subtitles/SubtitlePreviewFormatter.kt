package blue.mariner.mariner.subtitles

import blue.mariner.mariner.core.playback.PlaybackWebVtt

/** Sanitized, size-capped read-only preview text. */
data class SubtitlePreviewText(val text: String, val truncated: Boolean)

/**
 * Formats a server subtitle preview as plain text. WebVTT cues are parsed and
 * tags stripped with the core WebVTT rules; plain text falls back to control
 * and markup sanitization. Both input work and rendered output are capped.
 */
object SubtitlePreviewFormatter {
    const val MAX_OUTPUT_CHARS: Int = 20_000
    const val MAX_INPUT_CHARS: Int = 200_000

    private val tagPattern = Regex("<[^>]*>")
    private val controlPattern = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val blankLinesPattern = Regex("\\n{3,}")

    fun format(raw: String): SubtitlePreviewText {
        if (raw.isBlank()) return SubtitlePreviewText("", truncated = false)
        val inputTruncated = raw.length > MAX_INPUT_CHARS
        val bounded = if (inputTruncated) raw.take(MAX_INPUT_CHARS) else raw
        val cues = PlaybackWebVtt.parse(bounded)
        val cleaned = if (cues.isNotEmpty()) {
            sanitize(cues.joinToString("\n\n") { it.text })
        } else {
            sanitize(bounded)
        }
        val outputTruncated = inputTruncated || cleaned.length > MAX_OUTPUT_CHARS
        val text = if (cleaned.length > MAX_OUTPUT_CHARS) {
            cleaned.take(MAX_OUTPUT_CHARS).trimEnd()
        } else {
            cleaned
        }
        return SubtitlePreviewText(text = text, truncated = outputTruncated)
    }

    private fun sanitize(value: String): String = value
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(tagPattern, "")
        .replace(controlPattern, "")
        .replace(blankLinesPattern, "\n\n")
        .trim()
}
