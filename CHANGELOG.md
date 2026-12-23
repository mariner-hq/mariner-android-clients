# Changelog

All notable changes to Mariner for Android are documented here. The format is
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Mobile Library hub redesign: adaptive artwork-first cover grid using the
  existing mapped Home library covers through the scoped bounded artwork
  loader with Port Light fallback, readable wrapped library names and
  localized type/count metadata over a text-height-aware scrim that keeps
  every line at 4.5:1 on arbitrary bright or dark artwork, measured
  one/two/three-column layouts across compact phone, tablet portrait and wide
  tablet that scale the minimum column width for large text so wide tablets
  keep multiple columns and counts stay visible, and cohesive icon-led
  Discover tiles with one visible label for Favorites, Collections, Smart
  playlists, Genres, People and Watch parties that retain accessible action
  labels. Duplicate visible Library/Libraries and label/action headings are
  removed while heading semantics remain, and populated covers drop the
  repeated generic glyph. Refresh progress and inline retry errors stay
  visible below the masthead at the top or while scrolled without moving the
  retained grid content or covering covers; loading/error/empty states, all
  existing callbacks, reselect scroll-to-top and retained tab/Back behavior
  are preserved without a new endpoint,
  duplicate Home load or eager cover fetch; geometry, accessibility,
  bounded-load, production navigation and full-shell preview coverage
  (including compact landscape with insets, Arabic RTL at 200 percent text,
  missing art, bright white long names, long names and sparse or empty states)
  renders to `app-mobile/build/outputs/library-previews`.
- Mobile artwork-first Home hero and shelves: the existing `/home` content now
  promotes one spotlight (playable Continue watching with progress, else
  playable Up next, else eligible Featured) into a full-width backdrop stage
  with a localized scrim, bounded reading column, overlay masthead, title,
  compact metadata, overview when not resuming, progress and remaining time,
  and Resume or Play plus Details actions wired to the existing playback and
  detail routes. The promoted card is removed from its rail to avoid duplicate
  artwork, promoted Featured rails read More to discover, poster and library
  shelves adapt their card widths and cover artwork to tablet widths, compact
  landscape uses a shorter deliberate stage, and RTL at 200 percent text stacks
  actions while keeping content reachable. Tests cover selection, mapping,
  callbacks, single artwork loading, measured geometry and populated visual
  previews rendered with realistic synthetic scenes.
- Mobile persistent navigation shell: five primary destinations (Home,
  Search, Library, Downloads, Account) with a Material 3 bottom bar on compact
  widths and a persistent rail at 600dp or wider; per-tab retained back stacks,
  view models, saved state and reselect-to-root scroll signals with Back
  returning Home; session-isolated clearing on sign-out/account switch; legacy
  single-stack saved state migration; a Library hub preserving Favorites,
  Collections, Smart Playlists, Genres, People, Parties and library Browse
  entries; one shared session-scoped `/home` load across Home and Library;
  removed Home More sheet and redundant masthead controls with a visible Home
  Refresh action; hidden shell navigation during immersive playback and live
  parties; and production shell journey coverage for tab switching,
  back/reselect, recreation, sign-out and single Home loading.
- TV media card hierarchy: Home shelves, Browse entries and Browse libraries
  now share an artwork-first card with a tonal container and no heavy idle
  outline, aligned fixed-footprint cards for short and long titles, bounded
  two-line titles with ellipsis, readable metadata with adaptive width
  allocation so short years leave room for duration and watched state,
  measured text line slots for nonlinear font scaling, progress over the
  artwork edge, full untruncated accessible open labels, and a Port Light
  focus ring that never scales or reflows cards; geometry and semantic tests
  cover normal, 150% and 200% layouts plus RTL Arabic, and render visual
  previews for populated short and long titles.
- TV remote-first navigation shell: a persistent compact start rail for Home,
  Search, Library and Account with all localized labels expanded together over
  an overlay scrim without content jumps, a single Port Light focus ring on
  true focus, quiet selected filled tint and slim marker, unboxed inactive
  icons, stable brand and icon column, a single native clickable activation
  path for remote Center, Enter, NumPadEnter and semantics click without
  unpaired key-up activation, retained per-destination stacks, scoped
  view models and saveable state, Search D-pad escape to the selected rail at
  an empty query or native bidi layout cursor boundary with RTL mirroring,
  trailing whitespace, composing and modified-key guards while preserving
  cursor moves and keeping the search field on an explicit non-sensitive API,
  Back dismissing the IME before navigation, and
  reselect-to-root and Back-to-Home behavior, legacy saved-stack migration,
  hidden rail during immersive playback, RTL and responsive 5% overscan safe
  frame handling across compact and expanded states, 150% text bounds, shared
  reduced-motion observation for rail expansion and TV focus
  scale, removal of duplicate Home top-bar navigation while preserving Refresh,
  and production shell remote journey, focus and restoration coverage for both
  TV store flavors.
- Mobile sign-in keyboard layout: with the IME open, the decorative horizon,
  brand, tagline and heading collapse, scrolling clips to safe bounds, compact
  normal text keeps credentials and Connect above the keyboard, and large text
  scrolls naturally. The first step no longer repeats the Mariner title,
  prompts use the muted theme token, and the remote cleartext warning shows
  the normalized effective HTTP address on both steps without query, fragment
  or credential leakage or downgrade advice. TV and mobile credentials
  summaries show normalized addresses without query, fragment or embedded
  credentials and never echo invalid input, while login state diagnostics
  redact address, username and password.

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
- Milestone 6 watch parties and live events: verified party list/create/detail/
  join/leave/ready/start/chat/control/room-SSE and viewer-events contract
  (46 endpoints / 66 DTOs at the M6 milestone), pure party session/presence/
  chat/control/timebase sync and viewer-event policies, mobile party discovery
  store, Home Watch together entry/spotlight, ItemDetail Start/Join party
  actions, lobby seats/ready gate/join-live confirmation, shared-HLS live
  playback sync, paced chat and reactions, shared burn-in subtitle selection,
  viewer-event invalidation bus and six-locale strings.
- M6 review hardening: 45s SSE keepalive timeout, single authoritative bounded
  strict-UTF-8 SSE parser with atomic malformed-frame discard, Last-Event-ID
  reconnect header and typed Retry-After floor, removal of dead duplicate SSE
  parser/watchdog code, typed party mapping errors, revision-fenced lobby
  snapshots against SSE races, coalesced trailing viewer invalidations,
  background pause/resync and reliable application-scoped leave, shared-HLS
  404 re-mint recovery, natural end handling, non-404 Retry, terminal sheet/
  control guards, chat draft restore on background cancel, runtime reduced-
  motion observation, generic 409 conflict mapping and updated architecture/
  testing/release docs.
- Milestone 7 discovery breadth: verified favorites, collections, smart
  playlists, genres and people contract (70 endpoints / 73 DTOs against
  OpenAPI 0.4.3), collections membership XOR probe, source-compatible DTO
  ordering, mobile Favorites, Collections overview/detail and AddToCollection
  picker, localized Genres/Genre detail, People/Person detail, Smart Playlists
  list/detail/editor with recursive rules, lookups, debounced live preview,
  rule summaries and sort editing, navigation/Home/Search/ItemDetail/ShowDetail
  integration, six-locale genre catalog and canonical/open-tail labeling.
- M7 review hardening: complete 32-key canonical and open-tail provider genre
  labels, provider-to-metric mapping/reset with legacy preservation, resolved
  smart-playlist summaries with neutral unresolved placeholders, removal
  pagination offset/hasMore adjustment, retained detail route re-entry refresh,
  refresh-versus-load-more race fixes, editor save/load and stale lookup 401
  fences, accessibility current-value/selected/radio semantics, Apple/Web
  empty-sort default parity, add-to-collection copy fix and DTO source
  compatibility tests. Favorites filter/sort, People role/sort controls, grid
  People grid views and remote artwork/headshots remain deferred parity
  items; favorites filter/sort and People role/sort controls landed in M11.
- Milestone 8 account and onboarding: verified account/profile/password/
  preferences/devices/sessions/stats contract (82 endpoints / 86 DTOs against
  OpenAPI 0.4.3), additive persisted session profile fields and atomic
  server/account/profile fencing, Account profile card/edit, change-password,
  watch stats and monthly chart, own devices rename/merge/revoke, own sessions
  revoke with current-session protection, Home Account entry, signed-in
  storage notice banner, and modal five-step Welcome Tour with first-run
  preference completion/retry and manual replay.
- M8 review hardening: profile display-name precedence across login/restore/
  me/restart, visible persistence-failure notices with clearing, per-operation
  concurrent device/session mutation and refresh fences, modal tour Back and
  underlying-block semantics, device/session reloads after password/rename/
  merge, localized 30-second relative activity ticker and sub-hour duration
  formats, locale-fresh formatting, IME Next/Done and 8-character password
  validation, and robust wrong-password 401 probing via auth/me. Preferences
  settings UI, theme selector/runtime, avatar picker and remote avatar
  transport remain deferred M8 scope items.
- Milestone 9 preferences and preference-driven playback: registry-driven
  Preferences screen with optimistic/coalesced writes/reset/rollback,
  account-fenced preference repository, persisted runtime interface language
  with locale boot server-default resolution, Home refresh on ordering/
  language changes with hidden/loading invalidation drain, next-up countdown
  and autoplay, on-finish navigation, resume ask/resume/restart prompt, active
  default volume for standard/party playback, subtitle auto-selection from
  profile defaults with ISO 639 language normalization, and contract manifest
  refreshed to 83 endpoints / 86 DTOs including locale boot.
- M9 review hardening: background next-up/fetch/finish suppression and
  lifecycle-gated routes, retry from current position after HLS/reanchor
  failures, replay next-up re-offer, locale boot server default and hint copy,
  language-change Home metadata refresh, pending Home invalidation drain,
  resume prompt background recovery and preference re-resolution, Apple/Web
  subtitle parity without production device fallback, ISO 639-1/639-2
  foreign-audio matching, reset/submit/account-switch write fencing, Match my
  device DELETE semantics, unknown preference accessibility/reset, non-live
  countdown announcements, picker selected semantics, active volume updates
  and test locale hygiene. Theme runtime/theme boot, avatar picker and remote
  artwork/avatar/headshot transport remain deferred.
- Milestone 10 Android TV shell foundation: Hilt TV shell and encrypted
  session restore/sign-out with typed notices, global dismissible signed-in
  notice banner, retained navigation/back stack with per-destination stores and
  focus restoration, localized leanback Home/Browse/Item/Show/Season/Search/
  Account screens with D-pad/center/Back behavior, Media3 direct/HLS TV
  playback with lifecycle background/foreground policy, HLS validation/cleanup/
  reanchor duration preservation, malformed/unsafe ID decoding boundaries,
  no-HDR SDR default, one-time direct-to-HLS fallback notice while active, and
  226 consumed TV strings per locale across six locales.
- M10 review hardening: config/Activity recreation playback retention,
  background/foreground state and anchor preservation plus progress-regression
  fixes, global storage notices, malformed/unsafe ID crash boundaries, HLS
  validation/reanchor duration and forward-seek/503 tests, Home has-libraries
  empty state, full focus/back/sign-out confirmation semantics, playback scrim
  and wrapping title, fallback notice only while active, German TV register
  normalization, deterministic tests and corrected release TV checklist.
  TV subtitles/burn-in, markers/chapters, trickplay, next-up/autoplay/finish,
  resume prompt/restart/preferences/volume, account management beyond
  sign-out, offline downloads, favorites/collections/genres/people/smart
  playlists, parties, remote artwork, music/album UX and interface-language
  boot remain deferred on TV.
- Milestone 11 mobile discovery polish: shared Browse/Favorites/Person-credit
  filter sheet, ordered sort draft and grid/list controls with active-filter
  chips, Person-role credits via POST /api/v1/browse, 422 recovery controls
  with default-sort reset, account-fenced filter lookups with retry, trimmed
  discovery filter values, opaque filter rejection, People role/sort/direction
  controls, scrollable query/controls layouts and Home watch party start
  invitations.
- M11 review hardening: account-fenced genre/library/person-search/person-name
  lookups with stale 401 switch tests, Browse/Favorites/PersonDetail 422
  recovery and reset tests, favorites remove-versus-load-more paging-token race
  fencing for both server orderings, lookup error/retry state, Home invite
  progress eligibility and error/busy clearing with busy/error accessibility
  semantics, primary Featured handling, person credits empty-state footer
  suppression, RTL/large-font tests, SessionDiscoveryBreadthGateway browse
  body/fencing tests, localized unsupported-opaque and lookup-error strings,
  and explicit deferred parity for People grid view, wider server filter
  operators, music-library id exclusion and UTC-day Featured rotation.
- Milestone 12 theme runtime and remote artwork: theme catalog/profile
  selection/public boot parsing with account-scoped cached snapshots and
  auth/me expiry validation, complete Material3 ColorScheme token mapping with
  light/dark baselines and contrast tests, localized nine built-in theme names
  in six locales, show_rating_text capability, scoped bounded artwork fetch
  with typed image-serving endpoints pinned in the manifest (90 endpoints / 91
  DTOs), shared EXIF-aware exact-cap image loader/cache/retry/RemoteImage
  component, remote artwork/headshots/season art/avatars across mobile and TV,
  and lazy avatar pickers with TV Back ordering.
- M12 review hardening: background theme selection boot-stale foreground
  refresh, anonymous-boot expiry no-account-cache handling, image loader atomic
  configure/slot accounting/transient retry with Retry-After floor, mobile
  cast/crew headshots and season artwork, TV season artwork, image route
  contract coverage, typed built-in theme localization/upload fallback, lazy
  avatar grids and Back ordering, layout-role parsing tests and nit cleanup.
  Explicit M12 deferred gaps: layout roles parsed but not applied on Android;
  Collections overview and SmartPlaylist list rows have no poster paths;
  offline Downloads rows have no poster metadata; People grid remains
  unexposed.
- TV playback controls hide during steady play and reveal with a direction,
  Center or Enter; media keys act, Back exits from either state, Close
  appears on reveal; touch exploration keeps them up, system timeout extends the idle interval.
- Production-graph JVM/Robolectric shell smoke tests launch the real mobile
  and TV `MainActivity` instances through production Hilt DI, `hiltViewModel`
  lookup, a deterministic MockWebServer fixture and an in-memory test
  AndroidKeyStore provider; they cover encrypted session restore and mobile
  Account sign-out confirmation, and are JVM tests rather than APK
  installation or device instrumentation.
- Mobile sign-out lives only in Account under This device and requires
  confirmation that downloaded media on this device is removed while the
  server library and downloads are not deleted. Cancel and Back dismiss without
  signing out. Confirmation is scoped to the current signed-in session and
  cleared when that session changes; repeated confirm taps and duplicate
  `AppViewModel.signOut` submissions are guarded per session. Local session
  clear and local-only offline purge proceed while best-effort server logout
  runs, the purge removes only the signed-out account's downloaded copies on
  this device, and failed or pending local cleanup surfaces in a signed-out
  maintenance notice.
- Mobile Home media-first redesign: direct Search and Account in the masthead,
  grouped More sheet for Offline/Downloads, Discover destinations, Watch
  together and Refresh, ordered media sections with Watch together and
  Libraries after the leading section, accessible refresh/error feedback and
  compact/RTL/large-font reachability.
- Local dev launcher (`./scripts/dev.sh [mobile|tv|amazon]`): debug build with
  the Gradle wrapper, persistent dedicated phone/TV AVD creation or exact
  reuse, bounded boot and package-manager waits, data-preserving `-r` install,
  activity launch and a clear `--help`/error contract.
- Dev launcher AVD repair for new and existing stopped dedicated AVDs enables
  hardware keyboard input, keyboard lid open and GPU acceleration (`auto` or
  Linux `host`, with a `software` SwiftShader override) while preserving AVD
  data and unrelated settings. Running misconfigured AVDs are left untouched
  with restart instructions, unrelated devices are not modified, fake-SDK
  launcher tests run in guards, and local troubleshooting documents hardware
  keyboard focus and using the real server URL instead of the
  `media.example.com` placeholder.
- Local dev launcher desktop preview on Linux Wayland: when scrcpy is available
  in `PATH` or `~/.local/bin`, stopped dev AVDs start headless with the host GPU
  and `-feature -Vulkan`, and the launcher attaches scrcpy to the exact emulator
  serial with UHID keyboard input, no clipboard autosync, disabled hardware
  video decoding, a bounded size and private logs. Running headless dev AVDs
  reattach a closed preview, reuse existing or externally started
  serial-specific scrcpy processes without duplicate windows, and fail clearly
  when the viewer cannot start or scrcpy is missing; without scrcpy or outside
  Linux Wayland, stopped AVDs use the visible emulator window. Fake launcher
  tests cover the headless, fallback, reattach, duplicate, external detection
  and failure paths without touching real devices or windows.

### Fixed

- TV Home lower shelf focus now lands inside the shell's 5% overscan safe crop
  instead of ending at the screen edge. D-pad moves land the focused shelf
  heading at the top safe edge using measured inter-shelf spacing that covers
  the top safe inset on compact, standard and taller viewports, with floor
  rounding that never cuts the heading, trailing space measured from the final
  lower shelf so every lower shelf lands without adding a blank viewport or
  scrolling past content, and hero controls and the previous shelf fully
  offscreen instead of leaving clipped top slivers; horizontal row traversal,
  Back and rail reentry, RTL and the final shelf bring the focused shelf heading,
  card, metadata and focus ring fully inside the safe frame, Down at the final
  shelf stays on the current card without scrolling or opening the rail, while
  preserving hero and first-shelf geometry, and refresh failure notices no
  longer leave clipped metadata text at the screen bottom.
- TV Home Refresh keeps its focus target, focus ring and steady bounds while
  loading, after success and after failure in both hero and no-hero layouts,
  including single and repeated Center activation, loading and error
  live-region announcements, without refocusing after deliberate focus clear,
  header disposal or user navigation during Refresh. TV focusable surfaces now
  keep one clickable-owned focus target and key-up path instead of stacking a
  second focusable target that remote Center could enter mid-press.
- TV rail return into Home content now restores the last focused shelf/card
  identity instead of jumping to the nearest geometric card, including lower
  offscreen shelves in LTR and RTL, reordered or removed card fallback, and
  after a Search tab switch and Back, while keeping rail focus protected from
  unsolicited stealing and preserving lazy shelf composition.
- TV Home no longer steals focus from the navigation rail when a late load or
  background refresh publishes changed shelves while Home stays selected.
  Deliberate rail focus is tracked across the shell, pending Home focus
  requests are dropped on deliberate rail navigation, initial feed focus and
  Back identity restoration remain intact, and horizontal D-pad moves inside
  multi-column Library and Browse rows reach adjacent items before the shell
  consumes the toward-rail arrow in both LTR and RTL.
- TV sign-in with the keyboard open now reserves the IME-safe viewport for the
  focused field, warning or validation error and Connect with token margins. The
  measured server summary yields when it cannot fit, returns when the keyboard
  closes, and keyboard-open overflow keeps the focused field fully visible with
  token margins in short viewports while other actions stay reachable by
  scrolling across default, Arabic RTL and 150 percent text. Geometry tests use
  the real localized credential error and inset bounds and assert focus,
  unclipped field height, warning, action touch targets and comfortable margins
  above the keyboard.
- Unknown host failures, including wrapped causes, on mobile and TV now show the
  localized connection and server address guidance instead of claiming the
  device is offline, while timeout and certificate messages stay specific and
  no raw cause or host name is shown.
- Encrypted session persistence runs session serialization, cipher work and key
  lookup/creation on an injected worker dispatcher (`Dispatchers.IO` by
  default), keeping cipher and key work off the main thread while DataStore
  edits stay ordered. Malformed or tampered ciphertext and undecodable payloads
  clear only the matching record without a restore notice, while temporary
  Keystore/cipher access failures preserve the record, leave no active session
  or credentials, set the typed `SessionRestoreFailed` notice, and restore on
  retry after access succeeds. Corrupt-record cleanup removes the ciphertext
  only when it still matches the failed snapshot, and the encrypted-session
  pending-clear marker is rechecked inside its atomic edit, so delayed corrupt
  decodes or stale pending-clear reads preserve a replacement session.
  Persistence clear runs marker and ciphertext removal protected from caller
  cancellation and reports cancellation after that work completes. Cancellation
  during worker encryption or decryption leaves the stored record unchanged,
  and a write committed before caller cancellation is kept. Sign-out acceptance
  protects local session clear through the coordinator's scoped purge and
  restore-null completion from caller cancellation, skips remote logout after
  cancellation and still propagates cancellation to the caller.
- Signed-in mobile and TV Home and destination routes now receive
  saved-state-aware per-destination ViewModel owners, restoring production
  `hiltViewModel` lookup across navigation and recreation.
- Session publication now exposes the active client and credential state
  atomically with the session flow, preventing immediate collectors from
  observing a session without its client or triggering false expiry.
- Backgrounded mobile solo HLS playback now detaches its reader, keeps parked
  position/duration and subtitle choice, final-saves progress only from Ready,
  and starts a fresh HLS reader at the retained position on explicit Play (new
  `client_session_id`; the server may reuse a session ID); per-attempt reader
  IDs and account-fenced cleanup keep stale or delayed stop requests from
  affecting replacement readers or another account.
- TV Home shelves and cards load lazily, keep your place after Back or Activity
  recreation, and handle rapid D-pad moves and long shelves smoothly.
- Mobile system bar icons follow the resolved theme background polarity on
  runtime theme changes and configuration changes, choose dark or light icons
  from higher WCAG contrast against the background, keep API 24-25 navigation
  bars opaque with the embedded dark fallback, and reuse the shared shell test
  harness instead of duplicating production shell setup.
- The mobile window background now tracks the resolved theme alongside system
  bar icons, so status and navigation inset strips stay legible after runtime
  theme transitions, RTL locale Activity recreation and theme reset instead of
  showing the stale embedded dark window background.

## [0.1.0] - 2026-12-21

### Added

- Initial repository setup with project metadata, community files, issue and
  pull request templates, and repository branding.
- Android scaffold: Gradle wrapper and version catalog, convention plugins,
  mobile and TV app shells with Play Store and Amazon flavors, shared core
  modules for API, session, playback, offline storage, design and testing,
  ADR guards, scoped verification gates and CI workflow.
