package blue.mariner.mariner.core.api

import okhttp3.Headers

/** Extracts the server-issued device token from login `Set-Cookie` headers. */
internal object AuthResponseHeaders {
    private const val SET_COOKIE_HEADER = "Set-Cookie"
    private const val DEVICE_COOKIE_NAME = "mariner_device"

    fun deviceToken(headers: Headers): String? {
        for (header in headers.values(SET_COOKIE_HEADER)) {
            val pair = header.substringBefore(';')
            val separator = pair.indexOf('=')
            if (separator <= 0) continue
            val name = pair.substring(0, separator).trim()
            if (!name.equals(DEVICE_COOKIE_NAME, ignoreCase = true)) continue
            val value = unquote(pair.substring(separator + 1).trim())
            if (value.isNotEmpty()) return value
        }
        return null
    }

    private fun unquote(value: String): String =
        if (value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value.substring(1, value.length - 1)
        } else {
            value
        }
}
