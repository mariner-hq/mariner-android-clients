# Changelog

All notable changes to Mariner for Android are documented here. The format is
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Foundation hardening adapted from the Apple client: mount-scoped API
  credentials, retry policy, contextual 401 mapping, clear-text remote warning,
  Android Keystore encrypted session persistence, server/account-scoped offline
  paths, semantic typography/spacing/radius tokens, generated localization
  catalogues, OpenAPI contract manifest workflow, release build gate, pinned
  CI actions and stronger ADR guards.
- Milestone 1 auth/Home vertical slice: verified login/me/logout/home DTOs and
  client methods, session lifecycle with DataStore preferences and Hilt DI,
  shared Compose components and localized Login/read-only Home screens.
- M1 review hardening: pinned Kotlin DTO contract checks, localized error
  mapping and secret redaction, fail-closed sign-out markers, retained-client
  credential fencing, Home refresh/metadata/artwork semantics and expanded
  accessibility/large-font/RTL tests.
- Milestone 2 Discovery read path: verified browse, item, show, season,
  season-items and search endpoints/DTOs, shared discovery components and
  mobile Libraries/Browse/Detail/Show/Season/Search screens with navigation,
  paging and tests.
- M2 review hardening: search and browse cursor/offset paging with dedupe,
  configuration-change destination state retention, scoped `Accept-Language`
  and localized genre keys, detail placeholders/error preservation, actionable
  search suggestions and trailer links, TV count labels and accessibility
  semantics.
- Milestone 3 mobile playback: verified technical-info/playback-state/HLS/stream
  contract and scoped media requests, pure Media3 direct/HLS planner and
  progress policy, secure OkHttp Media3 data source, player screen and
  navigation route, progress sync, fallback and lifecycle cleanup.
- M3 review hardening: scoped per-URL/redirect Media3 credentials, 60-second
  playlist readiness polling, 503 Busy retries, HLS live-window anchor and
  far-forward reanchoring, direct resume anchor, unknown-duration progress
  suppression, background/Loading safety, replay-from-zero, crash-safe
  preparation, delivered-mode/error mapping, accessibility/layout fixes and
  pre-0.4.0 additive DTO defaults.
- Milestone 4 offline downloads: verified download list/options/request/
  cancel/retry/delete/file/original contract and scoped transport, Room v3
  migrations with account-scoped atomic file store and pending purge markers,
  WorkManager queue/worker/runtime ownership fencing, Downloads/Options UI,
  local-only sign-out purge, active preparation polling and zero-network local
  playback with persisted resume/progress and server-sync backoff.
- M4 review hardening: purge-marker write fences/no-resurrection, committed
  ready-copy preservation across server renditions, local-vs-server retry/
  cancel action mapping, local resume schema/APIs, expiry cleanup and failure
  retention, 206 validation, response user-ID checks, original/subtitle/HDR
  scope honesty, maintenance notices and accessibility/error-mapping fixes.
- Milestone 5 player extras: verified subtitle list/search/preview/download/
  delete/serve, markers/chapters, trickplay manifest/sprite and next-up APIs,
  pure subtitle/marker/trickplay/next-up rules, custom scoped WebVTT overlay
  with HLS/direct content timing, burn-in HLS selection, subtitle management,
  skip windows/chapters, bounded trickplay polling/decode/scrub previews and
  next-up card/navigation.
- M5 review hardening: explicit/forced/off subtitle choice state, background
  discovery without blocking playback, queued burn-in selection and honest
  controls outside Ready, stale-401 fencing, management refresh/lifecycle
  ownership, trickplay manifest/sprite self-heal and dimension/byte bounds,
  next-up missing_since/timeout/retry/context, bounded preview/error bodies,
  tolerant trickplay frames, marker polling lifecycle and six-locale strings.

## [0.1.0] - 2026-12-21

### Added

- Initial repository setup with project metadata, community files, issue and
  pull request templates, and repository branding.
- Android scaffold: Gradle wrapper and version catalog, convention plugins,
  mobile and TV app shells with Play Store and Amazon flavors, shared core
  modules for API, session, playback, offline storage, design and testing,
  ADR guards, scoped verification gates and CI workflow.
