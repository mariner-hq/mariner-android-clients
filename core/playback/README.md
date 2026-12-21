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

`PlaybackMediaRequest` pairs a `PlaybackSource` with scoped headers copied from
the caller's request builder. Its `toString` redacts header values. Build media
with `PlaybackMedia3Boundary.createMediaSource(request)`:

- `PlaybackMode.Hls` uses `HlsMediaSource.Factory`.
- `PlaybackMode.Direct` uses `ProgressiveMediaSource.Factory`.
- Both use a `DefaultHttpDataSource.Factory` carrying only the request's
  headers, with cross-protocol redirects disabled.

`PlaybackMedia3Boundary.createPlayer(context, request, startPositionMs,
playWhenReady)` attaches the source to an `ExoPlayer.Builder` player and
prepares it. `createPlayerBuilder(context)` exposes the plain builder for
callers that wire their own source setup. The app shell owns the player view
and player lifecycle.

## Manual device checks

JVM/Robolectric tests cover planning, progress policy, state transitions,
header redaction, Media3 source selection and scoped header delivery. Before
shipping player UI, verify on a physical phone/tablet and TV:

- Direct MP4 H.264/AAC plays and seeks with HTTP Range requests.
- MKV/WebM direct playback works when the device decoder supports the codec,
  and unsupported media uses adaptive HLS.
- HLS session start, playlist polling, playback and session end on unmount;
  `client_session_id` matches between start and end.
- Stream, HLS playlist and HLS segment requests carry `Authorization` and
  `X-Mariner-Device` only against the configured server origin, including
  after same-origin redirects, and a different-origin redirect drops them.
- HDR or 10-bit content falls back to SDR tone-mapped HLS when device HDR
  support is not advertised, and never crashes or silences playback.
- Progress saves wait for the 5 second delta, persist on pause/stop/end, and
  resume from the saved position; completed items start from the beginning.
- No session or device token appears in logcat, player UI state or saved
  instance state.
