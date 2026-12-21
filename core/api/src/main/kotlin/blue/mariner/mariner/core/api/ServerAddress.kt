package blue.mariner.mariner.core.api

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Normalizes user-entered server addresses into a stable base URL. */
object ServerAddress {
    private val schemePattern = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val hasSupportedScheme = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        if (!hasSupportedScheme && schemePattern.containsMatchIn(trimmed)) return null
        val withScheme = if (hasSupportedScheme) trimmed else "http://$trimmed"
        val url = withScheme.toHttpUrlOrNull() ?: return null
        if (url.host.isBlank()) return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null

        val path = url.encodedPath.trimEnd('/')
        val normalizedPath = if (path.isEmpty()) "/" else path
        return url.newBuilder()
            .encodedPath(normalizedPath)
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')
    }
}
