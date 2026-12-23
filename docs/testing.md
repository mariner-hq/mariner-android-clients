# Testing and verification

## Test strategy

- Pure Kotlin logic (server address normalization, scope validation, retry
  policy, JSON configuration, session state, playback source selection,
  offline path safety) runs as JVM unit tests with JUnit4.
- Android-backed logic (Room database, DataStore session persistence,
  resources, Compose component/screen tests) uses Robolectric on the JVM.
- Coroutines and flows are tested with `kotlinx-coroutines-test` and Turbine.
- Network boundary tests use MockWebServer, including credential scope,
  cross-origin redirect stripping, mount-boundary isolation, M1 auth/Home and
  M2 discovery browse/detail/season/search requests, pagination and error
  mappings.
- Localization and contract generators have stdlib Python unit tests that run
  in the guards gate, including drift and mutation probes; the pinned contract
  check parses Kotlin DTO sources and verifies their wire fields, optionality
  and schema mappings.
- Compose UI tests cover screen and shared-component behavior with Robolectric
  in JVM tests; emulator instrumentation is a later gate and never replaces
  JVM tests.
- Session tests cover sign-in, restore validation, offline restore, expiry,
  the four typed session notices, fail-closed pending-clear markers, retained
  client credential fencing, sign-out, persistence failures, late-response
  fencing and address preferences. `SessionStoreSignOutFenceTest` covers stale
  and same-user re-login fences and a mutation-lock-gated switch before
  execution; `SessionLifecycleCoordinatorTest` covers the coordinator skipping
  stale clear, playback release and purge; `SessionSignOutCancellationTest`
  covers cancellation during a gated persistence clear through
  `SessionStoreGateway`, completing exactly one scoped purge and restore-null
  without remote logout or stale actions. `SessionStorePublicationTest` covers
  one-owner publication: immediate collectors see a session with its
  authenticated client, credentials and theme-boot client; immediate
  validation from restore or sign-in does not false-expire; same-owner
  profile and `auth/me` metadata refreshes stay visible; account switch fences
  the retained client at publication; sign-out and expiry clear the retained
  client before published signed-out state; a cancelled restore during `auth/me`
  retains the cached session already published; and a cancelled sign-in before
  persistence keeps the previous account with its retained client credentials.
  Robolectric has no device AndroidKeyStore. JVM tests cover the injected
  AES-GCM cipher seam with an injected key provider, while production-graph
  JVM/Robolectric shell tests install the test-only in-memory
  `TestAndroidKeyStore` JCA provider so the production encrypted session path
  runs unchanged without an auth bypass. `AesGcmSessionCipherTest` separates
  corrupt ciphertext from injected Keystore/provider access failures, which are
  classified as unavailable. `EncryptedSessionPersistenceTest` covers worker
  dispatch with that seam: cipher work leaves the caller thread by default, the
  injected worker dispatcher runs cipher and injected key-provider work,
  write/read/clear ordering is preserved, corrupt ciphertext and invalid
  decrypted payloads clear the matching record, temporary key-access failure
  preserves the record and retry restores it, failures on write leave the
  stored session unchanged, cancellation during worker encryption or decryption
  leaves the stored record intact, a completed write is not discarded by
  cancellation after commit, a cancelled clear still completes marker/removal
  work so the session is removed and the next restore stays signed out, and
  delayed corrupt decodes or stale encrypted-session pending-clear reads
  preserve a replacement written meanwhile. `SessionStoreClearFailureTest`
  covers temporary restore failure leaving no active session or credentials,
  setting `SessionRestoreFailed` without a server request, preserving the
  record, and retry restoring and clearing the notice. Legacy stored sessions
  decode with additive identity defaults. These JVM tests do not exercise the
  real Android Keystore; the real `AndroidKeystoreSessionCipher` remains guarded
  by ADR-003 and the physical-device Keystore trace protocol in
  `docs/release.md`.
- M2 discovery tests cover browse cursor/offset paging and dedupe, season
  episode paging, search paging/query fencing/suggestion retry, detail and
  season error preservation, localized genre keys, scoped `Accept-Language`
  headers, shared `DestinationScopeStore` creation extras, isolated handles,
  saved-state round trips with uncomposed entries, popped or cleared state
  removal, and mobile/TV saved-state-aware destination owner retention across
  configuration changes, back stack/reset on sign-out/account switch, trailer
  links and accessibility semantics.
- Production-graph JVM/Robolectric shell smoke tests launch the real mobile
  and TV `MainActivity` instances with production Hilt DI and `hiltViewModel`
  lookups over shared `ShellFixtureServer`/`ShellWireFixtures` MockWebServer
  fixtures. These are JVM tests under Robolectric, not APK installation or
  device instrumentation; they exercise the production encrypted session path
  with the in-memory test Keystore and cover sign-in to Home, persisted-session
  restore, item detail/back and Activity recreation on compact phone and TV
  viewports, with no unexpected requests and protected-request auth assertions.
  Mobile system bar tests share the mobile shell harness and cover resolved
  theme background polarity against WCAG contrast (including mid-gray
  backgrounds and the white/black crossover), rendered status and navigation
  inset backgrounds and icon appearance across runtime theme transitions,
  configuration changes, RTL locale Activity recreation and sign-out reset,
  plus the API 24-25 opaque navigation bar fallback. Shell server waits drain
  Robolectric's paused main looper on each poll so pending theme boot,
  sign-out and event-stream continuations run under constrained CPU. Shared
  shell fixtures also serve account stats, devices, sessions and theme catalog,
  and account flows wait for those sections to settle before scrolling to
  sign-out so async layout growth cannot move the tapped control. Emulator
  instrumentation remains a separate later gate.
- Mobile screen tests cover Login/Home and M2 discovery loading, error, empty,
  loaded, refresh, paging, detail/show/season/search states, IME submit,
  remembered address, cleartext warning, stale account switch, navigation
  callbacks, accessibility semantics, large font and RTL behavior without
  hardcoded strings. Login coverage also includes production server-address
  validation without network calls, localized server-step errors before
  credentials, typed address/connection versus wrong-credential failure
  targets, focused editable server correction, atomic password clearing on
  normalized server changes, deferred remembered-address edits, stale-step
  restoration, and system Back from credentials returning to server before
  native Back exits. Measured login geometry tests dispatch status-bar and
  IME insets at 360dp x 640dp and assert safe-bound scroll clipping, collapsed
  brand/heading chrome, username/password/submit bounds above the IME (with
  and without the remote HTTP warning), natural large-text scrolling, real
  97dp landscape usable-height typing and IME Next focus visibility with
  labels and margins, and clearing stale credential-only errors on Back and
  Change server while preserving server-targeted guidance.
  Additional login tests cover normalized effective remote HTTP warning
  addresses without query or secret leakage on both steps, normalized
  credentials summaries that never echo invalid input, redacted state
  diagnostics, local-host warning exemption, non-repeating first-step heading,
  and muted prompt contrast in dark and light themes.
- Mobile Home layout and More-sheet tests cover media-section order and
  leading-section selection, wide Continue watching cards, Watch together
  spotlight/invitation and Libraries placement (including split Recently added
  rows), masthead Search/Account/More, grouped sheet callbacks, dismissal,
  disabled Refresh, compact/landscape reachability of complete cards and next
  sections, error/empty retry/Downloads recovery, maintenance/refresh feedback
  and scroll anchoring, tablet max-width centering, RTL/large-font behavior,
  bounded library chips, lazy recent rows, feed scroll restoration and
  duplicate-id key stability. These are Robolectric Compose tests of
  reachability in the JVM test harness, not installed-device layout, touch,
  TalkBack or physical-device checks; manual installed checks remain in
  `docs/release.md`.
- M3 playback tests cover planner/progress/state-machine rules, Media3 source
  and OkHttp data-source scoping/Range/redirect behavior, API playback
  endpoints/HLS status/DTO defaults, ViewModel/controller direct/HLS planning,
  resume anchors, playlist polling/timeout, 503 retry, fallback once, unknown
  HLS duration suppression, far-forward reanchor, solo HLS background detach
  and explicit Play recovery at the retained position (playing, paused,
  startup and parked seek), Ready final save versus interrupted startup
  without a final save, direct/local background resume, attempt-specific
  reader cleanup and fresh reader IDs even when a server session ID is reused,
  stale or delayed DELETE isolation, single-slot reconciliation retrying a
  scoped DELETE before extra transcode starts with fallback for failed or
  unknown starts and late responses, bounded reconciliation budget, gated
  reconciliation abort with temporary reader cleanup, overlapping supersession
  excluding claimed entries even across Busy retries, late original start
  preserving independently owned temporary cleanup, cleared/evicted/newer
  pending token fencing with bounded detached cleanup retry, reusable close
  versus terminal disposal that bounds request lifetime while keeping final
  progress and DELETE alive, stale 401 isolation, real SessionStore
  switch/expiry/logout/same-user-relogin cleanup fencing without anonymous or
  replacement deletes, parked subtitle overlay timing at non-zero anchors and
  parked seeks, replay-from-zero, item-ID validation, delivered-
  mode/error mapping, player screen states and accessibility/RTL/large-font
  layouts.
- M4 offline tests cover download API/media requests, Room v1->v2->v3 migration
  and local resume state, atomic staging/commit/containment, purge/delete
  markers and no-resurrection, single-copy-preserving multi-rendition sync,
  WorkManager unique work/worker execution/ownership/revocation/cancellation,
  scoped streaming transport/Range/206 validation/retry/error mapping, response
  user-ID validation, local-only sign-out/expiry purge ordering and maintenance
  notices, Downloads polling/actions/pending-purge state publication and
  no-clobber races/options honesty/error/expiry metadata, zero-network local
  playback/resume persistence/server backoff and fallback, plus
  accessibility/RTL/large-font screen tests.
- M5 player-extras tests cover subtitle API/preview bounds/tolerant trickplay
  frames/missing_since, selection/VTT overlay timing at direct/HLS/reanchor
  offsets, forced/off/auto semantics, background discovery, queued burn-in
  selections, stale-401 fencing, management refresh and retained lifecycle
  background cleanup, markers/chapters/skip windows/polling, trickplay
  manifest/sprite polling/self-heal/bounded content-type/dimension decode/cache
  reuse, next-up timeout/retry/missing guard/context/navigation, subtitle
  search/preview/download/delete states, scoped VTT/sprite fetch bounds and
  error mappings, offline/local extras skip and accessibility/RTL/large-font
  screen tests.
- M6 party/live tests cover party endpoints/DTOs/204/401/404/409 and the M6
  pinned 0.4.3 manifest snapshot (46 endpoints / 66 DTOs; current M12 total is
  90/91), single authoritative SSE parser
  bounds/strict UTF-8/malformed-frame discard/standalone retry/id/
  Last-Event-ID header across reconnects, 45-second timeout versus keepalive
  and real cancelled streams, Retry-After floor end-to-end through the
  production single-attempt gateway/coordinator, pure party room/lobby/chat/
  control/timebase sync rules and viewer-event routing/reconnect policies,
  typed mapping errors, party gateway session fencing, coalesced trailing
  invalidations for Home/Downloads/party discovery, revision-fenced lobby
  snapshots, join-live confirm/ready gate/leave dispatcher, live shared-HLS
  attach/404 re-mint recovery/natural end/controls/seek hold/no server session
  deletion, shared burn-in discovery/timeout, chat pacing/retry/draft restore/
  reactions/reduced-motion observation, terminal UI guards, background versus
  leave lifecycle, six-locale parity and accessibility/RTL/large-font screen
  tests.
- M7 discovery-breadth tests cover the 0.4.3 manifest (70 endpoints / 73
  DTOs), DTO fixtures and positional/destructuring source compatibility for
  `Person`/`BrowseRequest`/`MediaItem`, collections membership XOR rejection
  and 422 mapping, gateway account fencing, favorites/collections/genres/
  people/smart-playlist API/ViewModel/screen flows, 32-key canonical genre and
  six-locale parity plus open-tail/provider label handling, removal pagination
  offset/hasMore adjustment, retained CollectionDetail/SmartPlaylistDetail
  route re-entry refresh, refresh-versus-load-more races, provider metric
  support/reset/legacy preservation, smart-playlist rule tree/sort/summary and
  neutral unresolved lookup placeholders, editor save/load fencing, stale
  lookup 401 fences, accessibility current-value/selected/radio assertions and
  generated localization parity.
- M8 account/onboarding tests cover the 0.4.3 manifest (82 endpoints / 86
  DTOs), account/profile/password/preferences/devices/sessions/stats API
  mapping and wrong-password-versus-expiry probe semantics (including
  unexpected 401 wording and probe network failure), profile display-name
  precedence across login/restore/me/restart, legacy session migration and
  cross-server applyProfile fencing, signed-in storage notices and profile
  storage warnings, concurrent device/session mutation and refresh fences,
  password/device mutation reloads, modal Welcome Tour Back/semantics/focus/
  underlying-block, relative activity ticker past 90 seconds, sub-hour
  duration formatting, IME/focus/8-character validation, locale-change
  formatting, six-locale resource parity and accessibility/RTL/large-font
  Account/Tour screen tests. `AccountLocalizationParityTest` covers six-locale
  key parity across the account sign-out and appearance strings, generated
  mobile resources without TV leakage and absence of em dashes; translation
  meaning remains a manual review. `AccountSignOutTest` covers confirmation
  dialog rendering, Cancel and Back dismissal, double-confirm single
  submission, retry after rejection, stale confirmation clearing on account
  switch and same-user re-login, and compact large-font and Arabic layouts.
  `AccountScrollAnchorTest` covers late stats/devices/sessions expansion while
  scrolled to Sign out, stable bottom geometry and confirmation reachability,
  initial load staying at the top, mid-scroll offset preservation, viewport
  resize without forced anchoring and saved scroll restoration.
  `HomeAccountEntryTest` covers the optional Home account entry with no
  sign-out control. Outside-tap dismissal and sign-out-profile-loss behavior
  remain manual device checks in `docs/release.md`. `AppViewModelTest` covers
  duplicate sign-out single-flight, stale same-user re-login rejection with
  fresh-fence sign-out, a hanging first logout followed by a second session's
  sign-out, immediate local purge while logout hangs and pending-cleanup
  maintenance retry; the mobile production shell smoke test covers Account
  sign-out cancel/confirm back to Login, authenticated logout, local encrypted
  session removal and no download DELETE requests.
- M9 preferences/playback tests cover the manifest snapshot (now 90 endpoints /
  91 DTOs after M12),
  locale boot script parsing/bounds/content-type/errors, preference
  repository defaults/clamp/malformed/account fence/load failure/coalesced
  optimistic writes/rollback/reset/submit races/applied mismatch/401,
  Preferences screen controls/options/bounds/disabled wait/reset/unknown rows/
  selected-radio/slider focus/RTL/large-font, locale resolution profile ->
  device -> server default -> English/cold launch persistence/sign-out reset/
  Activity recreate/RTL/Accept-Language/Home metadata refresh, Home hidden/
  loading invalidation drain, next-up countdown/auto-play/background fencing/
  lifecycle-gated finish routes/replay re-offer/dismiss/account switches,
  finish home/details/stay, resume ask/resume/restart thresholds/prompt
  background recovery/preference change/offline/retry current position after
  HLS/reanchor failures, default volume standard/party clamp and active
  update, subtitle auto-selection without production device fallback/ISO
  639-1/639-2 normalization/foreign audio/manual override/forced behavior, and
  locale-restored test hygiene.
- M10 TV tests cover the 0.4.3 manifest (now 90 endpoints / 91 DTOs after M12),
  encrypted TV session
  restore/sign-out/notices/fencing, gateway blank/unsafe-ID and malformed-body
  decoding, detail/show/season identity mismatch and unsafe-ID filtering,
  Home `hasLibraries` empty states, global signed-in notice visibility/
  dismissal, Account Back/sign-out confirmation and focus restoration, Home/
  Browse/Detail/Search/Season focus fallback/D-pad/remote-key/RTL/large-font
  semantics, TV item detail platform accessibility nodes (separate title,
  actionable Play, overview, metadata and credits, non-action reading focus,
  missing disabled Play), deterministic focus ring rendering from focus state
  without waiting for interaction collection, reading focus paging with Center
  no-op and top-focus restoration, missing item initial Back ring, TV Home
  lazy shelf/card composed semantics (only composed shelves
  and cards appear in the semantics tree; network GET counts are not asserted),
  duplicate row/card key disambiguation with raw recent-row keys preserved,
  initial focus handoff from loading, keyed focus restoration across reorder
  and saveable-state recreation, same-shelf fallback when a focused card is
  removed and first-card fallback when its shelf disappears, top-navigation/
  refresh focus retention through background updates, removed pending-target
  invalidation, queued rapid D-pad moves into uncomposed shelves, horizontal
  same-shelf moves preserving vertical scroll with clipped large text, RTL
  horizontal traversal across offscreen cards, playback Activity/config
  recreation and composition disposal,
  background/foreground Loading/Ready/Paused/Failed/Ended anchors and final-
  save rules, HLS response validation/cleanup, 503 retry exhaustion,
  unexpected playlist status, forward `seekableEndMs` reanchor, zero/NaN/
  negative duration reanchor and unknown-duration progress suppression, no-HDR
  default, deterministic waits without wall-clock sleeps and six-locale TV
  string parity, plus TV sign-in validation, shared normalized effective
  warning addresses, normalized credentials summaries without query or
  fragment secrets, redacted state diagnostics, and TV sign-in IME geometry
  using real localized errors and measured insets at default, Arabic RTL and
  150 percent text with focused field, warning, error, actions and touch
  targets asserted clear of the keyboard. Short IME viewports assert focused
  server, username and password fields keep their full unclipped height and top
  and bottom bounds through resize, IME Next and focus return while other
  actions remain scrollable. Deferred TV surfaces are
  not tested because unimplemented;
  physical-device remote focus and bounded poster request evidence remain
  manual sign-off checks in `docs/release.md`.
- TV playback control tests cover `TvPlaybackControlsHolder` with an injected
  clock (idle deadline boundaries, progress ticks not resetting the deadline,
  interaction extending it, ineligible reveal and persistent visibility, 6
  second fallback notice and fallback entry reveal, touch exploration reveal
  and disabled auto-hide, recommended and infinite accessibility timeouts).
  Robolectric Compose tests cover focus restore without activation on
  directional/held Center reveal, repeated hide/reveal with rapid input,
  paused/buffering/error visibility and focus, hidden versus revealed media
  keys with held-repeat suppression, Back and Close exit, production touch
  exploration listener timeout recalculation, and remote/semantics slider seek
  and exit reachability. These are Robolectric JVM tests of deterministic
  state, key handling, focus and simulated accessibility behavior in the test
  harness; they do not prove physical TV/Fire TV remote input, real
  accessibility services or uninterrupted video rendering, which remain
  physical-device checks in `docs/release.md`.
- M11 discovery-polish tests cover shared filter/sort draft validation and 422
  recovery (Browse/Favorites/Person credits reset to filter-free default
  sorts), account-fenced genre/library/person-search/person-name lookups with
  stale 401 account switches and lookup failure retry, trimmed discovery
  text/provider compilation with unchanged smart-playlist stored rules, opaque
  filter rejection, People role/sort controls and scrollable RTL/large-font
  layouts, Home invite eligibility (progress, shows, music/album, primary
  Featured), invite error/busy clearing and accessibility semantics, favorites
  remove-versus-load-more paging-token races in both server orderings, and
  SessionDiscoveryBreadthGateway POST /api/v1/browse request/fencing parity;
  localization parity covers the new strings.
- M12 theme/artwork tests cover the 0.4.3 manifest (90 endpoints / 91 DTOs),
  theme boot script parsing/bounds/content-type/optional-auth expiry via
  auth/me, no wrong-account cache on anonymous boot, cached snapshot restore/
  sign-out clear/public signed-out uncached boot, background theme selection
  boot-stale foreground refresh, full Material3 role mapping with mariner-
  light/custom token equality and contrast, localized nine built-in theme
  names/descriptions with upload fallback, parsed layout/capability locks,
  scoped artwork fetch URL/redirect stripping/content-type/10 MiB cap/statuses,
  exact non-power-of-two downscale cap/aspect, JPEG EXIF orientation 6/8 and
  malformed safety, bounded transient retry/backoff/Retry-After floor/
  exhaustion, atomic namespace configure/concurrent load slot accounting,
  RemoteImage retryRevision/lifecycle resume, mobile/TV artwork/avatar path
  mappers and season/cast/crew/party/account rendering, lazy TV Home
  composition semantics for composed cards without asserting network GET
  counts, lazy avatar picker composition and TV overlapping Back ordering,
  typed image endpoint path/status contract coverage, six-locale mobile/TV
  string parity and RTL/large-font/TV focus tests.
- Shared design component tests cover buttons, fields, messages, top bars,
  cards, list rows, metadata rows, progress semantics, 48dp targets, click and
  read-only states, RTL and large font behavior. Rendered primary action tests
  measure composited label contrast at 100% and 200% across embedded and
  low-contrast custom dark/light palettes, while unit tests preserve valid
  custom pairs and verify low-contrast pairs fall back through semantic tokens,
  trusted black/white extremes, and the opaque action pair for mid-grey and
  translucent primary containers over bright and dark video frames. TV tests
  verify primary actions render the same resolved pair. The resolved pair is
  cached per immutable snapshot with an opaque fast path.
  Playback rendered tests cover both Skip prompt and hidden Skip action contrast
  across that matrix, including translucent primary over bright and dark video,
  plus soft landscape chrome scrim transitions, content support contrast and
  idle frame transparency.
- Prefer fakes and test doubles over mocking frameworks. No disabled, skipped
  or focused tests. Every test file carries `@Test`; key boundary symbols must
  be exercised by tests.

Every behavior change adds or updates tests. Test source directories exist in
every module so the pattern has one obvious home.

## ADR guards

- Check: `python3 scripts/adr/adr.py check`
- Regenerate index: `python3 scripts/adr/adr.py index --write`
- Run all guards: `bash scripts/adr/run-guards.sh`

Guards cover the Gradle toolchain and wrapper, module boundaries, networking
isolation and credential scope, encrypted session ownership, test presence and
enabled tests, design tokens (Kotlin and XML), generated localization parity,
RTL, Kotlin safety, package naming and file-size budgets, dependency allowlist
and pinned catalog, verification wiring, documentation/ADR hygiene,
server/account-scoped offline isolation, accessible typography/touch tokens,
release privacy and pinned CI, and the OpenAPI contract manifest.

## Verification gates

`bash scripts/verify.sh` runs applicable gates based on changed paths against
`HEAD` (including staged and untracked files). Every gate is independently
runnable:

| Gate | Command | Covers |
|---|---|---|
| `guards` | `bash scripts/verify/guards.sh` | ADR checks and static guards |
| `lint` | `bash scripts/verify/lint.sh` | ktlint and Android lint (warnings are errors) |
| `unit-test` | `bash scripts/verify/unit-test.sh` | `./gradlew test` across modules |
| `assemble-mobile` | `bash scripts/verify/assemble-mobile.sh` | `:app-mobile:assembleDebug` |
| `assemble-tv` | `bash scripts/verify/assemble-tv.sh` | both `app-tv` debug flavors |
| `release-build` | `bash scripts/verify/release-build.sh` | unsigned release builds for mobile and both TV flavors |

Scopes: `--scope=core` forces core gates, `--scope=app` forces app/lint/test/
assemble/release gates, `--scope=docs` runs guards only, and `--scope=all` or
`--all` runs everything. Other flags: `--only=a,b`, `--skip=a,b`,
`--base=<ref>`, `--list`.

A task is not done until applicable gates pass. Never disable a check to
silence a warning; fix the violation or amend the ADR and guard together.

## Local dev launcher

`./scripts/dev.sh [mobile|tv|amazon]` is a local-only helper, not a CI gate or
emulator instrumentation. It resolves the Android SDK from `sdk.dir` in
`local.properties`, `ANDROID_HOME` or `ANDROID_SDK_ROOT`, builds the selected
debug variant with the Gradle wrapper, creates or reuses the dedicated
`mariner-dev-phone` or `mariner-dev-tv` AVD, waits with bounded timeouts for
boot and a `package:/` response from `pm path android`, rechecks emulator
identity before install and launch, installs with
`adb -s <serial> install -r` to preserve app data and launches the matching
`MainActivity` after `am start -W` reports `Status: ok`, leaving the emulator
running and showing the app on the desktop. It never wipes AVDs, uninstalls the
app, touches non-emulator devices or downloads SDK packages. `--help` lists
targets, persistent AVD names, SDK resolution order, GPU mode override and
timeout overrides; a missing system image fails with the explicit `sdkmanager`
command. Only the selected target's system image is required, and `amazon` runs
on the Android TV emulator rather than Fire OS.

New and existing stopped dedicated dev AVDs are configured in place with
`hw.keyboard=yes`, `hw.keyboard.lid=no`, `hw.gpu.enabled=yes` and
`hw.gpu.mode=auto`, preserving AVD data and unrelated settings.
`MARINER_DEV_GPU_MODE=host` selects the Linux host GPU and
`MARINER_DEV_GPU_MODE=software` maps to `swiftshader_indirect` for software
rendering. A running dev AVD is never edited: if its config is outdated, the
launcher fails before build or install and prints the `adb -s <serial> emu kill`
and rerun instructions so app data is preserved on the next start. Unrelated
AVDs and non-emulator devices are never modified.

On Linux Wayland with scrcpy available in `PATH` or `~/.local/bin`, stopped dev
AVDs start headless with the host GPU and `-feature -Vulkan`, and the launcher
attaches scrcpy to the exact emulator serial with `--keyboard=uhid`,
`--no-clipboard-autosync`, `--hwdec=disabled`, a bounded preview size and
private logs. Running headless dedicated dev AVDs reattach a closed preview,
reuse an existing or externally started serial-specific scrcpy process without
duplicate windows, and fail clearly if the viewer does not start or scrcpy is
unavailable. Without scrcpy, or outside Linux Wayland, stopped dev AVDs fall
back to the visible emulator window.

`scripts/dev-test.sh` tests the launcher against a fake SDK, fake Gradle wrapper
and fake `avdmanager`, `emulator`, `adb`, `ps` and `scrcpy` in a temporary
directory with its own `HOME`, AVD home and restricted `PATH`, so it never
touches a real SDK, emulator, scrcpy or `~/.android`. It covers new phone and TV
AVD configuration, in-place repair of stopped AVDs with data and unrelated
settings preserved, GPU overrides, misconfigured running AVD restart
instructions without edits, reuse of a correctly configured running AVD and
unrelated running devices, Wayland headless scrcpy launch from `PATH` and
`~/.local/bin`, visible fallback without scrcpy, reattaching a closed preview
without duplicates, detecting externally started serial-specific previews, and
clear failures for missing or failing scrcpy. The guards gate runs it.

## CI

`.github/workflows/verify.yml` runs on `ubuntu-latest` with Temurin JDK 25,
installs Android platform 37.2 and build-tools 37.0.0, validates the Gradle
wrapper and runs `bash scripts/verify.sh --all`. Every GitHub Action is pinned
to a full commit SHA and the workflow requests read-only contents access.

`.github/workflows/upstream-contract.yml` runs weekly and manually: it checks
out server `main`, logs its revision and compares the pinned OpenAPI manifest
against `upstream/openapi/spec.json`. Emulator instrumentation is not yet part
of CI.
