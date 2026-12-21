package blue.mariner.mariner.core.playback

import okhttp3.OkHttpClient

/**
 * A Media3-ready playback request pairing a typed [PlaybackSource] with either
 * a scoped OkHttp client or, for header-free and local tests, static headers.
 *
 * For authenticated server media pass [httpClient] from the core/api scoped
 * media client (for example `MediaRequestResolver.mediaHttpClient()`). The
 * client's interceptors attach and strip credentials per actual request URL and
 * redirect hop; [headers] are ignored when [httpClient] is present so static
 * credentials can never leak to cross-origin redirects or out-of-scope HLS
 * playlist and segment URLs.
 *
 * [headers] remain supported for header-free/local tests and callers without an
 * OkHttp client. Header values are copied into an immutable map and are never
 * included in [toString], so logging the request cannot leak tokens.
 */
class PlaybackMediaRequest(
    val source: PlaybackSource,
    headers: Map<String, String> = emptyMap(),
    val httpClient: OkHttpClient? = null
) {
    private val scopedHeaders: Map<String, String> = buildMap {
        headers.forEach { (name, value) ->
            require(name.isNotBlank()) { "header name must not be blank" }
            require(!name.contains('\r') && !name.contains('\n')) {
                "header name must be single line"
            }
            require(!value.contains('\r') && !value.contains('\n')) {
                "header value must be single line"
            }
            put(name, value)
        }
    }

    internal fun headerMap(): Map<String, String> = scopedHeaders.toMap()

    override fun toString(): String =
        "PlaybackMediaRequest(source=$source, headerCount=${scopedHeaders.size})"
}
