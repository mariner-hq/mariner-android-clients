package blue.mariner.mariner.core.playback

/** One parsed WebVTT cue with content-time bounds in seconds. */
data class PlaybackSubtitleCue(val startSeconds: Double, val endSeconds: Double, val text: String)

/**
 * Minimal WebVTT parser for the player's text subtitle overlay and previews.
 *
 * Cue identifiers, cue settings and inline tags are ignored. Timing lines use
 * `mm:ss.mmm` or `hh:mm:ss.mmm` (comma decimals are accepted); malformed or
 * non-finite timing lines are skipped instead of failing the whole file.
 */
object PlaybackWebVtt {
    private val tagPattern = Regex("<[^>]*>")

    /** Parses valid cues in file order, skipping malformed timing lines. */
    fun parse(text: String): List<PlaybackSubtitleCue> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        val cues = mutableListOf<PlaybackSubtitleCue>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val arrow = line.indexOf("-->")
            if (arrow < 0) {
                index += 1
                continue
            }
            val start = parseTimestamp(line.substring(0, arrow))
            val end = parseTimestamp(line.substring(arrow + 3))
            if (start == null || end == null || end < start) {
                index += 1
                continue
            }
            val payload = mutableListOf<String>()
            var next = index + 1
            while (next < lines.size) {
                val candidate = lines[next]
                if (candidate.isBlank() || candidate.contains("-->")) break
                payload.add(candidate)
                next += 1
            }
            val cleaned = cleanCueText(payload.joinToString("\n"))
            if (cleaned.isNotEmpty()) {
                cues.add(PlaybackSubtitleCue(start, end, cleaned))
            }
            index = next
        }
        return cues
    }

    /**
     * Parses one WebVTT timestamp token into seconds. The first whitespace
     * separated token is used so trailing cue settings are accepted. Returns
     * null for malformed, negative or non-finite values.
     */
    fun parseTimestamp(raw: String): Double? {
        val token = raw.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        if (token.isEmpty()) return null
        val parts = token.replace(',', '.').split(':')
        if (parts.size != 2 && parts.size != 3) return null
        val seconds = parts.last().toDoubleOrNull() ?: return null
        if (!seconds.isFinite() || seconds < 0.0) return null
        val minutes = parts[parts.size - 2].toIntOrNull() ?: return null
        if (minutes < 0) return null
        val hours = if (parts.size == 3) {
            parts.first().toIntOrNull() ?: return null
        } else {
            0
        }
        if (hours < 0) return null
        return hours * 3600.0 + minutes * 60.0 + seconds
    }

    private fun cleanCueText(text: String): String = text
        .replace(tagPattern, "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .trim()
}

/**
 * Session-only subtitle sync helpers. Positive offsets show cues earlier
 * (`position + offset`), matching the Apple `SubtitleTiming` and WebUI layer.
 */
object PlaybackSubtitleTiming {
    const val MIN_OFFSET_SECONDS: Double = -30.0
    const val MAX_OFFSET_SECONDS: Double = 30.0
    const val STEP_SECONDS: Double = 0.5

    /** Clamps an offset to -30..30 seconds; non-finite values become 0. */
    fun clampOffset(seconds: Double): Double {
        if (!seconds.isFinite()) return 0.0
        return seconds.coerceIn(MIN_OFFSET_SECONDS, MAX_OFFSET_SECONDS)
    }

    /** Applies a step delta and clamps the result. */
    fun adjustOffset(current: Double, delta: Double): Double =
        clampOffset(clampOffset(current) + if (delta.isFinite()) delta else 0.0)

    /** Active cue text at content position shifted by the sync offset. */
    fun activeText(
        cues: List<PlaybackSubtitleCue>,
        positionSeconds: Double,
        offsetSeconds: Double = 0.0
    ): String? {
        if (!positionSeconds.isFinite() || !offsetSeconds.isFinite()) return null
        val target = positionSeconds + offsetSeconds
        val active = cues
            .filter { it.startSeconds <= target && target < it.endSeconds }
            .map { it.text }
        return if (active.isEmpty()) null else active.joinToString("\n")
    }
}
