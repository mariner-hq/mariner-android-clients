package blue.mariner.mariner.core.playback

/**
 * A Media3-ready playback request pairing a typed [PlaybackSource] with the
 * scoped headers supplied by the caller's request builder.
 *
 * Headers are copied into an immutable map and are never included in
 * [toString], so logging the request cannot leak tokens. The caller's scoped
 * request model owns header scoping; this type never expands or derives
 * credentials and requires no headers for local or other-header-free media.
 */
class PlaybackMediaRequest(val source: PlaybackSource, headers: Map<String, String> = emptyMap()) {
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
