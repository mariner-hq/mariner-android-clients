package blue.mariner.mariner.core.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Normalizes user-entered server addresses into a stable base URL. */
object ServerAddress {
    private val schemePattern = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    private data class ParsedAddress(val normalized: String, val url: HttpUrl)

    fun normalize(raw: String): String? = parse(raw)?.normalized

    internal fun host(raw: String): String? = parse(raw)?.url?.host

    /**
     * The normalized effective address when it will use plain HTTP, including
     * schemes inferred for hosts entered without one. Returns null for HTTPS,
     * incomplete input and unsupported addresses.
     */
    fun effectiveHttpAddress(raw: String): String? {
        val parsed = parse(raw) ?: return null
        return if (parsed.url.scheme == "http") parsed.normalized else null
    }

    /**
     * The normalized effective address when it uses plain HTTP on a remote
     * host, matching the sign-in cleartext warning. Loopback and local
     * network names return null, as do HTTPS and invalid addresses.
     */
    fun effectiveRemoteHttpAddress(raw: String): String? {
        val parsed = parse(raw) ?: return null
        return parsed.normalized.takeIf {
            parsed.url.scheme == "http" && isCleartextRemoteHost(parsed.url.host)
        }
    }

    /** True for plain HTTP hosts that are not loopback or local network names. */
    fun isCleartextRemote(raw: String): Boolean {
        val parsed = parse(raw) ?: return false
        return parsed.url.scheme == "http" && isCleartextRemoteHost(parsed.url.host)
    }

    private fun parse(raw: String): ParsedAddress? {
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
        val normalizedUrl = url.newBuilder()
            .encodedPath(normalizedPath)
            .query(null)
            .fragment(null)
            .build()
        val normalized = normalizedUrl.toString().trimEnd('/')
        return ParsedAddress(normalized, normalizedUrl)
    }

    private fun isCleartextRemoteHost(rawHost: String): Boolean {
        val host = rawHost.lowercase()
        return host != "localhost" &&
            host != "127.0.0.1" &&
            host != "::1" &&
            !host.endsWith(".local")
    }
}
