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

## Subtitle rules and side-loading

`PlaybackSubtitleTrack` models one track from the server
`GET /api/v1/items/{id}/subtitles` list. `PlaybackSubtitleSelection` mirrors
the Apple/WebUI resolver: `off` disables automatic selection while explicit
Off still shows the first servable forced text track; `always` and
`foreign_audio` prefer the profile language, optionally prefer a forced track,
then fall back to the container default. `PlaybackSubtitleSelectionPreference`
can additionally carry device-locale language codes from
`PlaybackSubtitleSelectionPreference.deviceLanguages(locale)` as a secondary
match after the profile language. Only `servable` tracks are selectable or
side-loaded.

Bitmap tracks are image-only. A track is a verified burn-in candidate only
when it is non-servable, `burnable`, is an image kind, and matches the current
item id. `PlaybackSubtitleSelection.verifiedBurnTrackId` gives the explicit
selection's verified HLS burn-in id, and `planSideLoad` returns `SideLoad`
(servable WebVTT), `BurnInOnly` (start HLS with `subtitle_track_id`),
`Unsupported` or `Off`. `PlaybackSubtitleConfiguration.fromTrack` returns null
for burn-in-only tracks so a bitmap track cannot be side-loaded by accident.
`PlaybackMediaRequest.subtitleConfigurations` attaches `SideLoad`
configurations to the Media3 `MediaItem` as `SubtitleConfiguration` entries
and wraps the main direct/HLS source with a WebVTT progressive subtitle
source using the same scoped transport. Subtitle requests follow the same
credential scope and redirect stripping as stream, playlist and segment loads.

`PlaybackSubtitleConfiguration.fromTrack` marks the app-resolved track
`explicitlySelected = true` by default while keeping server `is_default` and
`forced` metadata in `selectionFlags` (`isServerDefault`, `isServerForced`).
The boundary writes `effectiveSelectionFlags` (server flags plus Media3
`SELECTION_FLAG_DEFAULT` and `SELECTION_FLAG_AUTOSELECT` for explicit
selection) into the MediaItem and subtitle Format, so non-default tracks are
selection-eligible, and `createPlayer` installs a `TrackSelectionOverride`
for a single explicitly selected subtitle track when tracks become known.
The explicit selection contract is: one explicitly selected side-loaded track
is always the active Media3 text track; server default/forced flags remain
available for UI metadata and for callers that pass `explicitlySelected =
false`.

Side-loaded VTT cues stay in absolute content time. `PlaybackMediaRequest`
carries `subtitleContentOffsetSeconds` (0 for direct/full media, the HLS
`start_seconds` anchor for an anchored or reanchored session); the boundary
shifts cues into session-relative time with `PlaybackOffsetSubtitleParser`
before Media3 extraction. If an HLS session is re-minted while keeping the
same player, recreate or reprepare the request with the new anchor. The app
custom WebVTT overlay remains the primary accurate path for HLS offsets
because it evaluates cues directly in content time.

`PlaybackWebVtt` parses WebVTT timing and cleans cue text for the M5 custom
overlay and subtitle previews, skipping malformed or non-finite timing lines.
`PlaybackSubtitleTiming` is used by that custom overlay for content-time
lookup (`contentPositionSeconds`, `activeTextAtContentTime`) and window
alignment (`shiftCuesToWindow`); it also provides -30..30 second sync offset
clamping and stepping rules for callers that choose to expose sync controls.
The current M5 Android player UI does not expose sync-offset or style
controls; it renders the custom WebVTT overlay and restarts HLS for
burn-in-only subtitle tracks.

### Mapping SubtitleResponse (server OpenAPI 0.4.3)

| Server field | PlaybackSubtitleTrack field |
| --- | --- |
| `id` | `id` |
| `media_item_id` | `mediaItemId` |
| `language` | `language` |
| `title` | `title` (`label` prefers title, then uppercased language, then format) |
| `format` | `format` |
| `source` | `source` |
| `servable` | `servable` |
| `burnable` | `burnable` |
| `forced` | `forced` |
| `hearing_impaired` | `hearingImpaired` |
| `is_default` | `isDefault` |
| `track_index` | `trackIndex` |

`created_at` and `updated_at` are not needed for playback. `SubtitleTrackResponse`
from technical info lacks track id, `media_item_id`, `servable` and `burnable`,
so map only the full `SubtitleResponse` list. Resolve the side-load URI through
the `core:api` scoped media request helper for
`GET /api/v1/items/{id}/subtitles/{track_id}` (`text/vtt`). HLS burn-in uses
the existing `GET /api/v1/items/{id}/hls` query `subtitle_track_id` with the
verified burn-in id.

## Marker and chapter rules

`PlaybackMarkersResponse` models `GET /api/v1/items/{itemId}/markers` with
`PlaybackMarker` entries. Verified kinds are `chapter`, `intro` and `credits`;
verified sources are `embedded`, `detection` and `manual` (precedence manual >
detection > embedded). Unknown kinds or sources map to null through `fromWire`
and should be skipped by adapters. `analysis_status` maps through
`PlaybackMarkerAnalysisState.fromWire`; `absent` and `pending` report
`isAnalysisPending`.

`PlaybackMarkers.sortedForPlayback` applies server ordering (intro, credits,
chapters; source precedence; start time), `chapters` sorts valid chapters by
start and drops non-finite, negative or overflowing starts, and
`activeChapterIndex` highlights by chapter start (never end). `activeSkipMarker`
returns intro/credits markers within `[start, end)`, skipping invalid windows
and non-finite positions, with an optional minimum remaining-seconds threshold.
`PlaybackMarkerTimes` validates manual intervals (`start >= 0`, finite,
`end > start`, `end <= known duration + 0.5`), and
`PlaybackManualMarkersUpdate` models the `UpdateMarkersRequest` tri-state
(leave/clear/set) for `PUT /api/v1/items/{itemId}/markers` (admin only).

### Mapping MarkerDto and MarkersResponse

| Server field | Playback model field |
| --- | --- |
| `markers[].id` | `PlaybackMarker.id` |
| `markers[].kind` | `PlaybackMarkerKind.fromWire(kind)` |
| `markers[].start_seconds` | `startSeconds` |
| `markers[].end_seconds` | `endSeconds` |
| `markers[].title` | `title` |
| `markers[].source` | `PlaybackMarkerSource.fromWire(source)` |
| `markers[].confidence` | `confidence` |
| `analysis_status` | `PlaybackMarkerAnalysisState.fromWire` |

Map `UpdateMarkersRequest.intro` and `.credits` from
`PlaybackManualMarkersUpdate`: `Leave` omits the key, `Clear` sends null,
`SetTimes` sends `{ start_seconds, end_seconds }`.

## Trickplay rules

`PlaybackTrickplayManifest` models `GET /api/v1/items/{itemId}/trickplay`.
`normalized()` rejects missing sprite URLs, non-positive dimensions, grid
sizes or intervals, and zero/negative frame counts, so a zero-frame manifest
is unavailable (no usable tile, preview, or sprite request); it clamps
`frameCount` to the grid capacity and replaces malformed frame entries with
deterministic interval/grid values. A positive frame count with empty frames
keeps the interval fallback. `resolve(positionSeconds)` returns a
`PlaybackTrickplayTile` with frame index, timestamp, row/column and source
crop rectangle. Valid frame timestamps use the last frame at or before the
position, clamp before the first and after the last frame, and fall back to
`floor(position / interval)` with the same last-frame clamp when frame
metadata is empty. `spriteRequest` exposes the relative sprite path,
`image/jpeg` MIME and cacheability for the `core:api` scoped media resolver.

### Mapping TrickplayManifestResponse

| Server field | PlaybackTrickplayManifest field |
| --- | --- |
| `sprite_url` | `spriteUrl` |
| `thumb_width` | `thumbWidth` |
| `thumb_height` | `thumbHeight` |
| `tile_columns` | `tileColumns` |
| `tile_rows` | `tileRows` |
| `interval_seconds` | `intervalSeconds` |
| `frame_count` | `frameCount` (clamp `i64` into non-negative `Int`) |
| `frames` | `frames` parsed from `{ "t", "x", "y" }`; use empty list on malformed JSON |

The server serves the sprite at
`GET /api/v1/items/{item_id}/trickplay/sprite.jpg` with `image/jpeg` and
`Cache-Control: public, max-age=86400` (404 when not generated). Resolve that
through the `core:api` scoped media request helper; keep credentials inside
the configured server scope.

## Next-up rules

`PlaybackNextUpItem` maps the guarded `ItemResponse` fields (`id`, `title`,
`album_id`, `missing_since`). `PlaybackNextUpResult` models `Available`,
`None` (HTTP 204) and `TimedOut`. `PlaybackNextUpRules.decide` offers a next
item only when playback ended or reached a known duration within the
optional near-end threshold, the fetch returned an available item, and the
item is not blank, self, missing (`missing_since != null`), not playable
(`album_id != null`) or already offered. `PlaybackNextUpGate` remembers the
current item and last offered id until `reset(itemId)` so repeated ticks do not
raise duplicate offers. Apple parity defaults the threshold to 0, offering
only at playback end unless callers opt into an early near-end threshold.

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
- Requests with `subtitleConfigurations` attach Media3
  `SubtitleConfiguration` entries to the `MediaItem` and wrap the main source
  with one WebVTT progressive subtitle source per configuration in a
  `MergingMediaSource`, using the same data source factory. Explicitly
  selected configurations receive DEFAULT/AUTOSELECT flags and a single
  selected track is enforced with a `TrackSelectionOverride`; cue timing is
  shifted by `subtitleContentOffsetSeconds`.
- With `httpClient`, both use `PlaybackOkHttpDataSourceFactory` and
  `PlaybackOkHttpDataSource`. The data source sends only through the supplied
  client, maps `DataSpec.position` and `DataSpec.length` to HTTP `Range`,
  handles 200/206/416 (including skipping a 200 full body for a ranged
  request and EOF 416), exposes response headers and codes, caps invalid
  response error bodies at 4 KiB in `InvalidResponseCodeException`, and
  cancels an in-flight call while closing streams on `close()`.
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

## App M5 rendering note

The Android app renders selected servable WebVTT subtitles through the custom
Compose overlay driven by `PlaybackWebVtt`/`PlaybackSubtitleTiming` and does
not attach Media3 side-loaded subtitle configurations to avoid duplicate or
offset-inaccurate captions. The side-loaded configuration support in this
module remains a tested reusable boundary for future platforms/surfaces.
Burn-in-only tracks (PGS/DVD) are not side-loadable and restart HLS with the
verified `subtitle_track_id`. Subtitle sync-offset/style controls are not
exposed in the M5 UI; `PlaybackNextUpResult.TimedOut` is produced by the app
session with a bounded real-time timeout.

## Manual device checks

JVM/Robolectric tests cover planning, progress policy, state transitions,
header redaction, Media3 source selection and explicit subtitle selection,
side-loaded subtitle offset parsing, bounded error bodies, zero-frame
trickplay unavailability and scoped header delivery. Before shipping player
UI, verify on a physical phone/tablet and TV:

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
- The M5 custom WebVTT overlay renders the selected servable subtitle track
  in content time on direct and HLS playback, including a non-zero HLS
  `start_seconds` anchor and reanchor offsets, and leaves no stale cues or
  selection across item changes. Side-loaded Media3 WebVTT tracks select
  even when the server did not mark the selected track default/forced, load
  through the scoped OkHttp client, show credentials only inside the server
  scope, and align cues when `subtitleContentOffsetSeconds` matches the HLS
  anchor.
- Burn-in-only PGS/DVD tracks cannot be side-loaded; selecting one on HLS
  restarts the HLS session with the verified `subtitle_track_id`, and the
  choice is unavailable on direct playback.
- Intro/credits skip markers appear only inside their valid window, hide at
  window end and with an unmet remaining threshold, chapters highlight by
  start time, and absent/pending marker analysis polls without blocking
  playback.
- Trickplay thumbnails crop the correct sprite-grid tile, clamp before the
  first and after the last frame, and show a stable placeholder when the
  manifest is missing, zero-frame or malformed; sprite fetches stay in the
  scoped server.
- Next-up appears only after playback ends (or within an opted-in near-end
  threshold), never offers the current/missing/unplayable item twice, and
  stays hidden for HTTP 204 responses; callers map request timeout to
  `PlaybackNextUpResult.TimedOut` so timeouts stay hidden too.
- Progress saves wait for the 5 second delta, persist on pause/stop/end, and
  resume from the saved position; completed items start from the beginning.
- No session or device token appears in logcat, player UI state or saved
  instance state.
