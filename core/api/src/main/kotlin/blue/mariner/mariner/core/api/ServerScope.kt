package blue.mariner.mariner.core.api

import java.io.ByteArrayOutputStream
import okhttp3.HttpUrl

/**
 * Bounds authenticated traffic to one configured server origin and reverse-proxy
 * mount prefix. Paths are validated before scope comparison so encoded dot
 * segments or nested encoding cannot slip past the mount boundary.
 */
class ServerScope(baseUrl: HttpUrl) {
    private val base: HttpUrl
    private val mount: List<String>

    init {
        require(isWebUrl(baseUrl)) { "Server scope needs a web URL" }
        require(baseUrl.query == null && baseUrl.fragment == null) {
            "Server scope must not contain query or fragment components"
        }
        val segments = segments(baseUrl)
        require(segments != null && segments.none { it.contains('/') }) {
            "Server scope has an unsafe base path"
        }
        base = baseUrl
        mount = segments
    }

    fun contains(url: HttpUrl): Boolean {
        if (!isWebUrl(url)) return false
        if (!sameOrigin(base, url)) return false
        val candidate = segments(url) ?: return false
        return candidate.size >= mount.size &&
            candidate.subList(0, mount.size).zip(mount).all { (left, right) ->
                left.toByteArray().contentEquals(right.toByteArray())
            }
    }

    companion object {
        fun isWebUrl(url: HttpUrl): Boolean {
            val scheme = url.scheme.lowercase()
            if (scheme != "http" && scheme != "https") return false
            if (url.host.isEmpty() || url.host.contains('%')) return false
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
            return url.port in 1..65535
        }

        fun sameOrigin(left: HttpUrl, right: HttpUrl): Boolean =
            left.scheme.equals(right.scheme, ignoreCase = true) &&
                left.host.equals(right.host, ignoreCase = true) &&
                left.port == right.port

        fun safePath(encodedPath: String): Boolean {
            val decoded = percentDecode(encodedPath) ?: return false
            if (decoded.any { it.code < 0x20 || it.code == 0x7f }) return false
            if (decoded.contains('\\') || decoded.contains('%')) return false
            return decoded.split('/').none { rawSegment ->
                val name = rawSegment.substringBefore(';')
                name == "." || name == ".."
            }
        }

        private fun segments(url: HttpUrl): List<String>? {
            if (!safePath(url.encodedPath)) return null
            return url.pathSegments.filter { it.isNotEmpty() }
        }

        private fun percentDecode(raw: String): String? {
            val bytes = ByteArrayOutputStream()
            var index = 0
            while (index < raw.length) {
                val char = raw[index]
                if (char == '%') {
                    if (index + 2 >= raw.length) return null
                    val high = raw[index + 1].digitToIntOrNull(16) ?: return null
                    val low = raw[index + 2].digitToIntOrNull(16) ?: return null
                    bytes.write((high shl 4) or low)
                    index += 3
                } else {
                    bytes.write(char.toString().toByteArray(Charsets.UTF_8))
                    index += 1
                }
            }
            return bytes.toByteArray().decodeToString()
        }
    }
}
