package blue.mariner.mariner.core.playback.party

import java.text.BreakIterator

/**
 * Party chat limits, reaction whitelist and text normalization.
 *
 * Constants mirror server `PARTY_CHAT_*` values and the Apple `PartyChatPolicy`.
 * Server chat sanitization trims whitespace/newlines and removes control and
 * bidi override characters before enforcing the Unicode scalar length cap;
 * [normalizedText] applies the same normalization so over-long or stripped
 * messages fail before a request is sent.
 */
object PartyChatPolicy {
    /** Server chat ring depth. */
    const val MAX_HISTORY: Int = 50

    /** Server longest chat body in Unicode scalar values. */
    const val MAX_TEXT_LENGTH: Int = 500

    /** Server-authoritative reaction whitelist. */
    val REACTION_EMOJIS: List<String> = listOf(
        "\u2764\uFE0F",
        "\uD83D\uDD25",
        "\uD83D\uDE02",
        "\uD83D\uDC4D",
        "\uD83D\uDE2E",
        "\uD83D\uDE22",
        "\uD83D\uDE0D",
        "\uD83D\uDE4F",
        "\uD83C\uDF89",
        "\uD83D\uDE05"
    )

    /** Incoming text toasts shown while chat is closed. */
    const val MAX_TOASTS: Int = 4
    const val TOAST_DURATION_SECONDS: Double = 5.0

    /** Flying-over reactions shown at once. */
    const val MAX_VISIBLE_REACTIONS: Int = 4
    const val REACTION_VISIBLE_SECONDS: Double = 2.8

    /** Client send pacing, above the server's 300 ms / 1 s per-member floors. */
    const val TEXT_SEND_GAP_MILLIS: Long = 350L
    const val REACTION_SEND_GAP_MILLIS: Long = 1050L

    /** Maximum throttled retries after the initial send attempt. */
    const val MAX_SEND_RETRIES: Int = 5

    /** Client queue bound so a stalled send path cannot grow memory forever. */
    const val MAX_PENDING_OUTBOX: Int = 64

    /**
     * Trims whitespace/newlines, strips control and bidi override characters,
     * then rejects empty or over-500-scalar bodies. Returns the normalized
     * body or null when invalid.
     */
    fun normalizedText(text: String): String? {
        val trimmed = text.trim()
        val filtered = buildString {
            var index = 0
            while (index < trimmed.length) {
                val codePoint = trimmed.codePointAt(index)
                if (!Character.isISOControl(codePoint) && !isBidiOverride(codePoint)) {
                    appendCodePoint(codePoint)
                }
                index += Character.charCount(codePoint)
            }
        }
        if (filtered.isEmpty()) return null
        if (filtered.codePointCount(0, filtered.length) > MAX_TEXT_LENGTH) return null
        return filtered
    }

    /**
     * Clamps a draft to [MAX_TEXT_LENGTH] Unicode scalar values without
     * splitting a grapheme cluster, matching Apple `clampedDraft`.
     */
    fun clampedDraft(text: String): String {
        if (text.codePointCount(0, text.length) <= MAX_TEXT_LENGTH) return text
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val result = StringBuilder()
        var scalars = 0
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val cluster = text.substring(start, end)
            val clusterScalars = cluster.codePointCount(0, cluster.length)
            if (scalars + clusterScalars > MAX_TEXT_LENGTH) break
            result.append(cluster)
            scalars += clusterScalars
            start = end
            end = iterator.next()
        }
        return result.toString()
    }

    fun isValidReaction(emoji: String): Boolean = emoji in REACTION_EMOJIS

    private fun isBidiOverride(codePoint: Int): Boolean =
        codePoint in 0x202A..0x202E || codePoint in 0x2066..0x2069
}
