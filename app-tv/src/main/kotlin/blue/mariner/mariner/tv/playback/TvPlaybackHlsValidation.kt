package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ServerScope
import blue.mariner.mariner.tv.gateway.TvServerIds
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/** Validates HLS session responses before any session state or URL is used. */
internal fun validateHlsSession(
    session: HlsSessionResponse,
    serverUrl: String?
): MarinerError.Decoding? {
    if (!TvServerIds.isValid(session.sessionId)) {
        return decodingFailure("Invalid HLS session id")
    }
    if (!isValidHlsPlaylistUrl(session.masterPlaylistUrl, serverUrl)) {
        return decodingFailure("Invalid HLS playlist URL")
    }
    if (!session.startSeconds.isFinite() || session.startSeconds < 0.0) {
        return decodingFailure("Invalid HLS start position")
    }
    if (!session.durationSeconds.isFinite() || session.durationSeconds < 0.0) {
        return decodingFailure("Invalid HLS duration")
    }
    return null
}

internal fun isValidHlsPlaylistUrl(rawUrl: String, serverUrl: String?): Boolean {
    val raw = rawUrl.trim()
    if (raw.isEmpty() || raw != rawUrl || raw.any(Char::isWhitespace)) return false
    if (raw.any { it.isISOControl() } || raw.startsWith("//") || raw.contains('#')) return false
    val base = serverUrl?.trim()?.takeIf(String::isNotEmpty)?.let(::parseUri) ?: return false
    val baseScheme = base.scheme?.lowercase(Locale.ROOT)
    if (baseScheme != "http" && baseScheme != "https") return false
    if (base.host.isNullOrBlank()) return false
    if (raw.startsWith("/")) {
        val path = raw.substringBefore('?')
        return path.length > 1 && ServerScope.safePath(path)
    }
    val candidate = parseUri(raw) ?: return false
    val candidateScheme = candidate.scheme?.lowercase(Locale.ROOT) ?: return false
    if (candidateScheme != "http" && candidateScheme != "https") return false
    if (candidate.host.isNullOrBlank() || candidate.host.contains('%')) return false
    if (candidate.rawUserInfo != null || candidate.rawFragment != null) return false
    if (candidate.port !in -1..65535) return false
    val rawPath = candidate.rawPath
    if (rawPath.isNullOrEmpty() || rawPath == "/") return false
    if (!ServerScope.safePath(rawPath)) return false
    if (!sameOrigin(base, candidate)) return false
    val basePath = base.path?.split('/')?.filter(String::isNotEmpty).orEmpty()
    val candidatePath = candidate.path?.split('/')?.filter(String::isNotEmpty).orEmpty()
    if (candidatePath.size < basePath.size) return false
    return basePath.zip(candidatePath).all { (left, right) -> left == right }
}

private fun parseUri(raw: String): URI? = try {
    URI(raw)
} catch (_: URISyntaxException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun sameOrigin(left: URI, right: URI): Boolean =
    left.scheme.equals(right.scheme, ignoreCase = true) &&
        left.host.equals(right.host, ignoreCase = true) &&
        effectivePort(left) == effectivePort(right)

private fun effectivePort(uri: URI): Int = when {
    uri.port != -1 -> uri.port
    uri.scheme.equals("https", ignoreCase = true) -> 443
    else -> 80
}

internal fun decodingFailure(message: String): MarinerError.Decoding =
    MarinerError.Decoding(IllegalArgumentException(message))
