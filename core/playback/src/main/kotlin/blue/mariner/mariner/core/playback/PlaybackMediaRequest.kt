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
 * [subtitleConfigurations] attaches servable WebVTT tracks as Media3
 * `SubtitleConfiguration` entries. Subtitle requests use the same scoped
 * transport as the media source, so credentials also follow the configured
 * server scope for subtitle loads. Each configuration's `explicitlySelected`
 * marks the app-resolved active track; the boundary applies explicit
 * DEFAULT/AUTOSELECT selection flags and a single-track selection override so
 * the selected track renders even when the server did not mark it default or
 * forced. Burn-in-only bitmap tracks are never represented here; use
 * [PlaybackSubtitlePlan.BurnInOnly] and request HLS burn-in with the server's
 * `subtitle_track_id` query parameter instead.
 *
 * [subtitleContentOffsetSeconds] is the absolute content time that Media3
 * timeline position 0 represents. Direct/full-media playback uses 0; an HLS
 * session started or reanchored at `start_seconds` passes that anchor value.
 * Side-loaded WebVTT cues are authored in absolute content time, so the
 * boundary shifts cue timestamps by `-subtitleContentOffsetSeconds` during
 * extraction to keep them aligned with the session timeline. The app's custom
 * overlay remains the primary accurate path because it can evaluate cues
 * directly in content time with [PlaybackSubtitleTiming].
 *
 * [headers] remain supported for header-free/local tests and callers without an
 * OkHttp client. Header values are copied into an immutable map and are never
 * included in [toString], so logging the request cannot leak tokens.
 */
class PlaybackMediaRequest(
    val source: PlaybackSource,
    headers: Map<String, String> = emptyMap(),
    val httpClient: OkHttpClient? = null,
    subtitleConfigurations: List<PlaybackSubtitleConfiguration> = emptyList(),
    val subtitleContentOffsetSeconds: Double = 0.0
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

    val subtitleConfigurations: List<PlaybackSubtitleConfiguration> =
        subtitleConfigurations.toList()

    init {
        require(
            subtitleContentOffsetSeconds.isFinite() &&
                subtitleContentOffsetSeconds >= 0.0
        ) {
            "subtitle content offset must be non-negative and finite"
        }
    }

    internal fun headerMap(): Map<String, String> = scopedHeaders.toMap()

    override fun toString(): String = if (subtitleConfigurations.isEmpty()) {
        "PlaybackMediaRequest(source=$source, headerCount=${scopedHeaders.size})"
    } else {
        "PlaybackMediaRequest(source=$source, headerCount=${scopedHeaders.size}, " +
            "subtitleCount=${subtitleConfigurations.size})"
    }
}
