# Changelog

All notable changes to Mariner for Android are documented here. The format is
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.0.0-rc.1] - Candidate

The first Android 1.0 candidate covers phones, tablets, Android TV,
Google TV and Fire TV. The apps share playback and session handling.
The [release guide](docs/release.md) covers APK verification and distribution.

### Added

- Phones and tablets can resume downloaded titles when Home cannot connect.
  Offline progress survives restarts and syncs on reconnection when the server
  supports it and the viewing history still matches.
- Mobile and TV use playback revisions to protect completed titles from stale
  saves. Watch parties check for missed pauses after reconnecting or when
  a playback control fails.
- Cancelling artwork or live event requests closes unread responses even when
  cancellation arrives immediately after the headers.
- Mobile and TV sign-in use the latest password edit when you press Done or
  Enter immediately after typing. Clearing the field and quickly retyping
  preserves the new input.
- Fixed a date conversion that marked new downloads as expired. Refreshing
  Downloads now schedules valid copies that previously showed a 1970 date.
- Mobile can resume prepared fragmented MP4 downloads whose initial headers
  omit the duration. If the duration is still unknown, progress stays local.
- Downloads now marks copies expired while the list is open. TV Home updates
  progress after playback and directs viewers to Library when there are no
  highlights.
- Mobile persistent navigation finish: compact phones use a floating inset
  tonal bottom capsule with deliberate breathing room and a true capsule
  selection highlight in the elevated highest surface tone, and tablets at
  600dp and above use a matching inset rail, with optically balanced custom
  glyphs that gain a slightly heavier selected weight and a restrained tonal
  selection transition that snaps when system animations are off. Selected and
  unselected foregrounds resolve through contrast-safe semantic tokens across
  production light/dark and custom themes while preserving the five
  destinations and order, independent tab stacks, full labels when they fit a
  capsule slot with safe padding and otherwise adaptive icon-only layout with
  selected title and non-overlapping tooltips, 48dp targets, RTL 200 percent
  and unoccluded content and keyboard insets. Preview and evidence captures
  scan full rendered bitmaps for distinct colors and populated regions without
  retry loops, assert populated Download rows and 48dp actions with the
  wide-tablet threshold restored to 8, and cover production server dark/light;
  rendered full-shell before/after evidence covers Home, Search, Account and
  Downloads at 360x640, 411x891, Arabic RTL 200 percent and tablet with local
  photographic fixtures.
- Mobile Home iOS visual fidelity: the cinematic stage photograph now bleeds
  behind the status bar where the edge-to-edge shell supports it while the
  overlay masthead stays inside safe drawing insets, a theme-aware top scrim
  keeps status icon polarity legible in dark and light themes including over
  scrolled rails when the hero leaves the inset, and the photo feathers
  smoothly into diffuse art-derived tint sampled from the same
  single-fetch decoded artwork. The expanded heavy spotlight title, 28dp
  section rhythm, 20dp phone gutters and deliberate rail spacing follow the
  Apple Home composition. Continue Watching and Up next rails now use fixed
  212dp 16:9 cards with adjacent content visible on phones and tablets,
  metadata with real rounded-up remaining time and a discreet independent 48dp
  Play or Resume affordance only for genuinely playable cards, with existing
  routes, state, single-hero artwork loading, progress mirroring, 360x640 long
  title actions, RTL 200 percent, contrast, accessibility and reduced motion
  preserved. Full-shell previews for the same local photographic fixture and
  multi-item feeds at 360x640dp, 411x891dp and tablet render to
  `app-mobile/build/outputs/home-previews`.
- TV Home installed fixes: the directional hero scrim protects the full
  wrapping title column over bright wave artwork while keeping the focal end
  vivid and full-bleed, one quiet closely fitted round backdrop behind Loading
  and Refresh keeps the single focused Port Light ring at 3:1 or better and
  the Loading text at 4.5:1 or better without moving action geometry, and
  measured shelf placement keeps lower shelf headings whole inside the 5% safe
  frame or below the fold at rest after refresh failure or long titles without
  removing scrollable content. Large-text shelf spacing drops the oversized
  dead gap while safe focus landing stays measured, and progress cards
  prioritize the complete localized watched percentage in Arabic RTL 150%
  without shrinking type while retaining the full year and percentage in
  accessibility metadata. Regression coverage includes bright artwork, large
  text and RTL at 1280x720 213dpi, and previews render to
  `app-tv/build/outputs/tv-home-previews`.
- TV edge geometry follow-up: partially visible Home shelf cards keep their
  full natural artwork and captions as decorative peeks while the interactive
  and accessibility target is clipped to exactly the visible horizontal slice
  inside the shelf safe viewport, so RTL 150% peeking cards no longer report
  outer bounds beyond the left safe edge; focused last cards still land fully
  inside the safe crop with enabled actions and preserved focus. Item detail
  cast and crew headings are grouped with their first credit and either stay
  whole inside the 5% safe frame together or move entirely below the fold at
  rest, keeping the inline synopsis without a fake Overview heading and
  preserving lower reading paging and accessibility. Regression tests cover
  RTL 150% platform accessibility bounds, horizontal and vertical peeks, safe
  last-card activation, item detail heading folding, and fixture-photo
  full-shell previews.
- TV detail redesign for movies, episodes, shows and seasons: cinematic
  full-bleed backdrop heroes with directional feathered scrims that leave the
  opposite focal art vivid and mirror for RTL, a quiet directional Back arrow,
  and one cohesive start-aligned copy column pairing the poster card beside
  the complete text block, confident 10-foot typography, concise metadata
  with genres, an unlabelled short synopsis with the full Overview section
  reachable below when it overflows, and a high-contrast accent icon-led Play
  pill with breathing room. Hero metadata is not repeated in the lower Details
  rows, localized season numbers stay visible for custom-named seasons in
  season rows and hero metadata without repeating localized default or blank
  names, missing years and specials,
  show seasons and season episodes use lazy keyed lists with deterministic
  remote D-pad traversal, immediate first meaningful focus and saveable focus
  identity restoration across Back, playback and rail return. Item, show and
  season detail enter the non-activating reading area to traverse lower
  metadata and credits with bounded overlapping pages and return to the last
  focused choice. Item detail keeps the portrait poster fallback via the
  backdrop rendition, and all detail artwork including cast/crew headshots
  stays bounded to visible rows. Missing artwork uses a bounded Port Light
  placeholder card, missing items keep Back focused with disabled Play, RTL
  150% mirrors the safe content column without mirroring artwork, and existing
  actions and server contract fields are preserved with no invented Play.
  Full-shell previews render to `app-tv/build/outputs/tv-detail-previews`, with
  remote-mode D-pad, safe-crop, RTL, missing-art and bounded-request coverage
  for both TV store flavors.
- Mobile Downloads redesign: the offline library now renders as compact,
  unboxed rows instead of boxed cards. A small refined Port Light tile anchors
  a bold title, concise quality, size and meaningful-expiry summary, one
  purposeful status indicator, essential waiting and failure information, slim
  determinate or indeterminate progress with a concise percentage and
  accessible description, and quiet icon-and-label actions (teal Play, tonal
  cancel/retry, localized Details) that keep 48dp targets without heavy
  outlines or form-like full-width buttons. Details expands a polished panel
  with the complete localized metadata list, including subtitle track, HDR,
  delivered dynamic range, size, progress, expiry and device, plus a quiet
  delete action that still requires confirmation; delete is not repeated on
  every row. The mapper preserves every metadata fact in both `metadata` and
  `rowDetails` (including HDR alongside delivered mode, subtitle track and
  progress) and adds a concise summary list. A saved-on-device summary heads a
  measured lazy grid with one readable column on phones and accessibility text
  and two open columns on wide tablets, while compact landscape tightens the
  row so the first download and its actions fit inside safe insets.
  Server-versus-local cancel and retry labels, busy and error live regions,
  inline refresh and action errors, pending deletion and all existing delete
  confirmations, account fencing, polling, race protections and offline
  playback behavior are preserved with no storage, network or server contract
  change; offline rows never request artwork and keep the bundled Port Light
  placeholder. Loading, empty, error and pending deletion states use an
  unboxed Port Light horizon composition with a compact retry pill. Full-shell
  production-faithful previews render to
  `app-mobile/build/outputs/downloads-previews` for populated phone, mixed
  progress phone, phone details, empty, error, pending deletion, compact
  landscape with insets, tablet portrait, wide tablet and Arabic RTL at 200
  percent text.
- Mobile Library Browse redesign: the library browse destination now opens on
  an adaptive lazy poster grid that mirrors the Apple browse density, with a
  100dp minimum poster width (144dp for larger text and one full-width
  accessible horizontal card per entry at accessibility text sizes), 2:3 poster
  art with square music art, poster Card requests with Backdrop-only fallback,
  and Port Light placeholders for missing artwork. One unified adaptive header
  carries back, title, muted type and live item or show count, trailing
  refresh, filter and sort icon actions with active badges and indicators, a
  compact segmented grid/list selector and a horizontal removable active-filter
  rail; wide headers stay one row, narrow and large-text headers stack the
  same action group, and short landscape keeps the first result title and
  selectable artwork above the navigation inset. Poster cards use restrained
  hairline art edges with canvas captions, list rows drop double card frames
  for compact canvas-captioned thumbnails, and Load more is a compact text
  action. All existing filter sheet rules, compound sort sheet, active chips,
  empty and filtered-empty states, refresh progress and retry, load-more
  paging and retry, and browse-to-detail callbacks are preserved without new
  endpoints or server contract changes. Duplicate-entry keys stay
  collision-free, RTL mirrors controls and columns without mirroring art, and
  repeated loads, overlapping loads, retries and refreshes do not duplicate
  page requests while large libraries load only one page until more is
  requested. Geometry, bounded artwork, request lifecycle, preview and
  production shell tests cover 360dp and 411dp phone, compact landscape with
  insets, tablet portrait and landscape, list mode, active filters, long
  titles, missing art, Arabic RTL at 200 percent text, detail Back, tab return
  and Activity recreation, and full-shell photo preview evidence renders to
  `app-mobile/build/outputs/browse-previews` using local-only photo fixtures
  with distinct art across tablet tiles.
- Mobile Search redesign: Search is a primary destination with a debounced
  native search field, clear-query action, all/movies/TV shows/people scope
  controls using the existing `/search` type parameter (and an accessible
  scope menu at large text), server suggestion actions, and honest discovery,
  loading, error/retry, results, people-only, tab-empty, filtered-empty and
  empty states with polite live-region result announcements. Typed queries
  debounce for 300ms, explicit button and IME submit bypass debounce and
  dismiss the keyboard including compact landscape, stale debounced and
  in-flight requests are cancelled and fenced, duplicate submits are ignored,
  client-side music filtering preserves raw server paging offsets, all scope
  shows matching people immediately while filtered media keeps paging, counts
  report only visible loaded results instead of the media-only server total,
  people scope does not page, and query, scope, results and scroll are retained
  across Back and tab switches with no new search history persistence or server
  contract change while a new search after clearing resets scroll through an
  opaque numeric result identity. Controls pair the native field with an
  intrinsic explicit submit and scopes below, compact landscape shares one row
  of field, submit and scope controls and dense result rows so the first
  result stays visible with a restrained inline suggestion, and saved state
  never persists raw query text. Results use an adaptive lazy artwork-first
  grid with kind labels, wrapped titles and metadata, Port Light missing-art
  fallback, poster Card and Backdrop-only renditions, lazy Avatar headshots and
  distinct people rows; phones use two columns, tablets use measured
  multi-column grids and a compact submit instead of a full-width button, and
  large text uses one full-width horizontal card per result with bounded
  artwork. Geometry, request lifecycle, bounded artwork, presentation, parity,
  production navigation and full-shell preview coverage render to
  `app-mobile/build/outputs/search-previews` for phone, compact landscape with
  insets and IME and with suggestion, tablet portrait and landscape, long
  names, missing art, Arabic RTL at 200 percent text, discovery, empty, error
  and populated states.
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
  detail routes. The ambient stage tint shares one fetch and decode with the
  visible backdrop and clears on artwork path or account namespace change, and
  custom hero, card and refresh progress mirror fill and travel in RTL. The
  promoted card is removed from its rail to avoid duplicate artwork, promoted
  Featured rails read More to discover, poster and library shelves adapt their
  card widths and cover artwork to tablet widths, compact landscape uses a
  shorter deliberate stage, and RTL at 200 percent text stacks actions while
  keeping content reachable. Tests cover selection, mapping, callbacks, single
  artwork loading, delayed real-loader sharing, stale-tint clearing, RTL canvas
  pixel direction, measured geometry and full-shell visual previews rendered
  with realistic synthetic scenes across Arabic RTL at 200 percent text,
  compact Search and tall Account full-shell destinations and an episode hero with
  remaining time and a long title.
- Mobile persistent navigation shell: five primary destinations (Home,
  Search, Library, Downloads, Account) with a Material 3 bottom bar on compact
  widths and a persistent rail at 600dp or wider; icon-only compact bottom bar
  items at large text or long translations preserve full semantic labels and
  long-press tooltips while showing a centered localized selected destination
  name above the icons without clipping or reducing 48dp targets; per-tab
  retained back stacks,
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

- TV Home and detail hero text legibility on light and low-contrast themes:
  hero copy now resolves a semantic foreground against the active canvas
  background and directional scrim through `TvHeroMediaColors`, keeping dark
  semantic copy on light themes, light media copy on dark themes, readable
  accent labels, missing-art treatments and real photographic backdrops
  without opaque text boxes or layout and focus changes. Full-shell rendered
  regression tests cover embedded, production server and low-contrast custom
  themes plus missing, bright photographic and dark photographic artwork,
  with 36 proof images and measurements in
  `app-tv/build/outputs/tv-hero-contrast-previews`.
- Mobile and TV Account Appearance now load the theme catalog once per account
  scope and stop automatic retries after an empty 200 catalog or a failed
  request, eliminating the `/api/v1/themes` request loop while keeping explicit
  retry, mobile refresh, theme selection, scope changes and stale response
  isolation intact.
- Remaining action contrast on Downloads, party accents, TV Home and TV detail:
  mobile Downloads Play, live and lobby party badges, selected shared-subtitle
  rows and unread chat badges now use the cached `PortLightActionContainer` and
  `PortLightActionContent` pair instead of pairing accent fills with unrelated
  `on-primary` or background tokens, and TV Home and TV detail primary actions
  share the same resolved pair. Accent foregrounds, loading indicators,
  selected option indicators, inline retry and top-bar actions use cached
  `PortLightForeground`, resolved once per immutable theme snapshot against
  every semantic surface so lists and cards run no per-card contrast scans.
  TV secondary Home and detail actions resolve readable content over their
  scrim, and focused primary and secondary TV actions draw one unmistakable
  high-contrast two-band focus ring without moving action geometry: a light
  `FocusRing` over a dark `FocusRingSeparator` inset on dark themes and the
  opposite on light themes, resolved once per immutable snapshot against every
  semantic surface so no per-card contrast scan runs. Rendered contrast and
  focus tests cover embedded, production server dark/light, bright photo,
  missing art and low-contrast custom themes for primary, secondary, loading
  and disabled states, checking focused-versus-unfocused deltas at known ring
  positions, complete perimeter coverage and contrast against the adjacent
  surround, with paired focused and unfocused full-shell proof images and
  measurements in `build/outputs/action-contrast-previews`.
- TV nested detail Back focus now restores the originating season or episode
  directly by stable identity instead of parking on the expanded Home rail.
  Back from episode detail to season detail, season detail to show detail and
  playback to detail marks a content focus restore so a transient rail fallback
  cannot claim deliberate rail ownership, while intentional rail entry/return,
  Home focus, playback and tab navigation stay unchanged. Show and season detail
  wait for lazy layout before deciding scroll, preserve exact restored scroll
  and focused bounds when the saved row is visible, scroll only for offscreen
  targets, restore saved identity after async loading, map missing targets to
  the first available row instead of the footer, and fall back to Back on empty
  lists; tests cover both TV flavors, RTL 150%, missing art, async loading,
  offscreen and missing-target cases.
- Mobile Home contrast, long-title geometry and adaptive navigation polish:
  Home Resume, Play, featured Details and party actions now resolve the Port
  Light brand pair through `core:design` (`PortLightActionContainer` and
  `PortLightActionContent`) so the resolved brand accent is preserved while
  foreground text clears 4.5:1 and leading Play, Info and Together icons clear
  3:1 across embedded and production server dark/light themes, low-contrast
  custom themes, Arabic RTL 200 percent, disabled and loading states instead of
  pairing Port Light with the unrelated `on-primary` token (the installed
  1.89:1 Resume failure). Secondary and disabled surfaces resolve readable
  semantic foregrounds through `accessibleContentFor`. Long spotlight titles
  step down from display to headline typography and the portrait hero art
  height fits measured content so the 360x640dp normal-scale sample keeps its
  full title and full 48dp Resume and Details actions in the first viewport
  with cinematic art and accessible scroll intact. Adaptive bottom-bar
  tooltips now offset above the measured selected-title row instead of
  overlapping it, and rendered regression tests cover production themes,
  Arabic RTL, long-title previews and tooltip geometry; full-shell photo
  previews and measurements are produced by `HomePreviewTest` and
  `HomeContrastRegressionTest`.
- Mobile Home and navigation follow-up: RTL 200 percent progress bars on the
  hero and cards fill from the right and refresh travel mirrors, the ambient
  stage tint shares the single delayed fetch and decode with visible artwork and
  clears immediately on artwork path or account namespace change, and icon-only
  compact bottom navigation restores a centered visible selected destination
  name without clipping or reducing 48dp targets while retaining semantic labels
  and tooltips. Focused tests cover RTL canvas pixel direction, delayed
  real-loader sharing and stale-tint clearing, all five tab selections, restored
  visible-title assertions and full-shell preview evidence at Arabic RTL 200
  percent, compact Search and tall Account full-shell destinations and an episode hero
  with remaining time and long title.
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
