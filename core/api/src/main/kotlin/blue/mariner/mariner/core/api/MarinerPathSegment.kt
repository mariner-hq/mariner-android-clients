package blue.mariner.mariner.core.api

/**
 * Escapes a server identifier into one URL path segment. Only RFC 3986
 * unreserved characters pass through; everything else is percent-encoded and
 * unsafe traversal input is rejected before a request can be built.
 */
object MarinerPathSegment {
    private const val HEX = "0123456789ABCDEF"

    fun encode(raw: String): String {
        require(raw.isNotEmpty()) { "Path parameter must not be empty" }
        val encoded = buildString {
            for (byte in raw.encodeToByteArray()) {
                val value = byte.toInt() and 0xFF
                if (isUnreserved(value)) {
                    append(value.toChar())
                } else {
                    append('%')
                    append(HEX[value shr 4])
                    append(HEX[value and 0x0F])
                }
            }
        }
        require(ServerScope.safePath("/$encoded")) {
            "Path parameter contains an unsafe segment"
        }
        return encoded
    }

    private fun isUnreserved(value: Int): Boolean = value in 'A'.code..'Z'.code ||
        value in 'a'.code..'z'.code ||
        value in '0'.code..'9'.code ||
        value == '-'.code ||
        value == '.'.code ||
        value == '_'.code ||
        value == '~'.code
}
