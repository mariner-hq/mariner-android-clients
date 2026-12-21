# core:playback

Pure playback rules and the Media3/ExoPlayer boundary for Mariner Android.
Module code stays independent of `core:api` DTOs; app shells and API adapters
map server responses into these models.

## Playback planning

`PlaybackPlanner.plan(probe, capabilities)` chooses `PlaybackMode.Direct` or
`PlaybackMode.Hls` and reports a `PlaybackReason`, including probe fallbacks,
unsupported container/codecs, and HDR or high bit depth limits. Null, pending,
failed, unrecognized and incomplete probes always fall back to adaptive HLS.

`PlaybackCapabilities` describes what the device and Media3 can play. Its
defaults follow the container extractors bundled in `media3-extractor` and
common Android MediaCodec decoders. Matroska, WebM, MPEG-TS and AVI are direct
candidates because Media3 supports their extractors, unlike AVPlayer's native
container list. High bit depth and HDR direct playback are opt-in through
`highBitDepthVideoCodecs` and `hdrVideoCodecs`; populate them from device
decoder and display probing where available. `PlaybackPlan.requestHdr` asks the
server HLS session for HDR output only when the source is HDR or high bit
depth, the server reports `hdr_output_available`, and the advertised
`hdr_output_codec` is supported by the device HDR capability set.

`PlaybackPlanner.expectedMode` hides probe fallbacks from detail-screen labels.
`PlaybackPlanner.fallbackAfterPlaybackError` builds the explicit HLS plan after
a direct-play runtime failure. `PlaybackPlanner.resumePosition` ignores
completed, invalid and non-positive saved positions and clamps to a known
duration.

### Mapping TechnicalInfoResponse (server OpenAPI 0.4.3)

Populate `PlaybackProbeSummary` as follows:

| Server field | PlaybackProbeSummary field |
| --- | --- |
| `probe_state` | `probeState` via `PlaybackProbeState.fromWire` |
| `summary.container` | `container` |
| `summary.video_codec` | `videoCodec` |
| `summary.audio_codec` | `audioCodec` |
| `summary.video_pix_fmt` | `videoPixFmt` |
| `summary.video_profile` | `videoProfile` |
| `summary.color_transfer` | `colorTransfer` |
| `summary.resolution_width` | `resolutionWidth` |
| `summary.resolution_height` | `resolutionHeight` |
| `summary.duration_seconds` | `durationSeconds` |
| `source_hdr` | `sourceHdr` |
| `high_bit_depth` | `highBitDepth` |
| `hdr_output_available` | `hdrOutputAvailable` |
| `hdr_output_codec` | `hdrOutputCodec` |

`summary` is present only for an `ok` probe. Leave summary fields null when
`summary` is null. `audio_tracks` and `subtitle_tracks` are not needed for
direct vs HLS planning.

## Progress policy

`PlaybackProgressPolicy` is a pure policy for `PUT /api/v1/items/{id}/playback-state`.
Periodic updates are throttled by a 5 second absolute position delta, matching
the Apple `PlaybackProgressRecorder`, so backward seeks also trigger. Crossing
the server's 95 percent completion threshold bypasses the throttle. Explicit
seeks save immediately, final updates always save, and duplicate final writes
at the same position are skipped after success. Updates below the server's 5
percent ignore floor are skipped; positions are clamped to duration; invalid,
negative or non-finite values are rejected explicitly. Call `onSaveSucceeded`
only after the request succeeds; a failed save leaves throttle state unchanged
so it can be retried. Call `reset()` for a new item.

## Media3 boundary

`PlaybackMediaRequest(source, headers, httpClient)` pairs a `PlaybackSource`
with either a scoped OkHttp client or static headers. For authenticated server
media the app passes the core/api scoped client, for example
`MediaRequestResolver.mediaHttpClient()`; its interceptors attach and strip
`Authorization`, `X-Mariner-Device` and `Accept-Language` per actual URL and
redirect hop, including HLS playlist and segment loads. When `httpClient` is
present, `headers` are ignored so static credentials can never leak across
same-protocol cross-origin redirects or to out-of-scope absolute segment URLs.
The static `headers` map remains for header-free and local tests only. Header
values are copied immutably and never appear in `toString`.

Build media with `PlaybackMedia3Boundary.createMediaSource(request)`:

- `PlaybackMode.Hls` uses `HlsMediaSource.Factory`.
- `PlaybackMode.Direct` uses `ProgressiveMediaSource.Factory`.
- With `httpClient`, both use `PlaybackOkHttpDataSourceFactory` and
  `PlaybackOkHttpDataSource`. The data source sends only through the supplied
  client, maps `DataSpec.position` and `DataSpec.length` to HTTP `Range`,
  handles 200/206/416 (including skipping a 200 full body for a ranged
  request and EOF 416), exposes response headers and codes, and cancels an
  in-flight call while closing streams on `close()`.
- Without `httpClient`, the header-free/local fallback stays on
  `DefaultHttpDataSource` with cross-protocol redirects disabled.

`PlaybackMedia3Boundary.createPlayer(context, request, startPositionMs,
playWhenReady)` attaches the source to an `ExoPlayer.Builder` player, always
calls `seekTo(startPositionMs)` after attaching the source and before
`prepare()` (including 0), then prepares it. Growing HLS playlists are live to
Media3; the explicit seek anchors them to the session start instead of the
live-window default. `createPlayerBuilder(context)` exposes the plain builder
for callers that wire their own source setup. The app shell owns the player
view and player lifecycle.

## Manual device checks

JVM/Robolectric tests cover planning, progress policy, state transitions,
header redaction, Media3 source selection and scoped header delivery. Before
shipping player UI, verify on a physical phone/tablet and TV:

- Direct MP4 H.264/AAC plays and seeks with HTTP Range requests.
- MKV/WebM direct playback works when the device decoder supports the codec,
  and unsupported media uses adaptive HLS.
- HLS session start and playback begin at the session anchor (including media
  position 0 on a growing live playlist), playlists/segments load through the
  scoped OkHttp client, and unmount ends the session with the same
  `client_session_id`.
- Stream, HLS playlist and HLS segment requests carry `Authorization`,
  `X-Mariner-Device` and `Accept-Language` only against the configured server
  origin and mount; a same-protocol cross-origin redirect and an out-of-scope
  absolute segment URL drop all three headers.
- Ranged seeks send `Range` and handle 200/206/416 on direct and HLS media;
  cancelling or leaving playback closes and cancels active media transfers.
- HDR or 10-bit content falls back to SDR tone-mapped HLS when device HDR
  support is not advertised, and never crashes or silences playback.
- Progress saves wait for the 5 second delta, persist on pause/stop/end, and
  resume from the saved position; completed items start from the beginning.
- No session or device token appears in logcat, player UI state or saved
  instance state.
