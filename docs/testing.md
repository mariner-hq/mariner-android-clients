# Testing and verification

The ADR-013 guard runs `python3 -B scripts/release/test_android.py` to
check release triggers, tag formats, package identity and missing artifacts.
Companion tests exercise the Play signing checks, sealed archive rejection,
key backup and environment safeguards, and CycloneDX dependency graphs.
After `bash scripts/verify.sh --all`, `python3 -B scripts/release/rehearse.py`
checks all three APKs and two bundles with separate temporary keys. It tests
wrong signers, unsigned entries, encryption and recovery, then removes the
keys and outputs. The release workflow runs the same rehearsal and exports
the release runtime graphs with `python3 -B scripts/release/sbom.py build/release/SBOM.cdx.json`.
See the [release guide](release.md) for publication and signing requirements.

## Test strategy

Both TV flavors exercise launcher artwork at TV density, media session
transport commands and audio focus loss. Verify actual launcher placement,
voice remote commands and interruptions on Fire TV before store submission.

ADR-004 reserves `*Fixture.kt` and `*Fixtures.kt` for shared test setup
that can stand alone without a test method. Each module needs an annotated
test, and the disabled-test check applies to fixtures too.

The API streaming suites share `ResponseBodyFixture.kt`. Artwork and subtitle
cancellation tests hold the reader after its first byte, cancel the job and
release the read before checking cancellation and closure. Request arrival
alone does not establish that the client owns a response body. Subtitle
preview tests also count bytes read at the OkHttp boundary: oversized declared
lengths must fail before reading, and unknown lengths stop at the first buffer
that crosses the cap.

- Pure Kotlin logic (server address normalization, scope validation, retry
  policy, JSON configuration, session state, playback source selection,
  offline path safety) runs as JVM unit tests with JUnit4.
- Android-backed logic (Room database, DataStore session persistence,
  resources, Compose component/screen tests) uses Robolectric on the JVM.
- Coroutines and flows are tested with `kotlinx-coroutines-test` and Turbine.
- Network boundary tests use MockWebServer, including credential scope,
  cross-origin redirect stripping, mount-boundary isolation, M1 auth/Home and
  M2 discovery browse/detail/season/search requests, pagination and error
  mappings. `ApiClientFixtures` shares request and header checks. Cancellation
  tests wait for the request to reach the server and verify the exception
  inside the suspended call. Contract fixtures pair each DTO serializer with
  typed value assertions independently of endpoint path checks.
- Localization and contract generators have stdlib Python unit tests that run
  in the guards gate, including drift and mutation probes; the pinned contract
  check parses Kotlin DTO sources and verifies their wire fields, optionality
  and schema mappings.
- Compose UI tests cover screen and shared-component behavior with Robolectric
  in JVM tests; emulator instrumentation is a later gate and never replaces
  JVM tests.
- Mobile visual tests share window/IME insets, synthetic artwork, theme cases
  and capture checks in the `visual` test package. Feature tests specify the
  expected artwork, regions and thresholds. Artwork captures sample a 12 by 18
  grid; dense screens check all pixels and require variation in at least eight
  of nine tiles. Neither capture path requests images on behalf of the UI.
- Mobile offline gateway tests use `gatewayTest` for a per-test
  Room database, temporary file store, clock, session and recording scheduler.
  `connectedGatewayTest` adds a loopback server and a matching session and
  account key. Child operations finish before the database and files are released.
  `OfflineLifecycleFixture` shares session setup for sign-out and purge tests.
  `DownloadsRequestsTest` checks cancellation and purge recovery after failure.
- Mobile Home and navigation suites share screen and shell hosts, chrome
  interactions and preview capture through `HomeScreenFixture`,
  `HomePreviewFixture`, `NavigationShellFixture`, `NavigationChromeFixture`
  and `NavigationPreviewFixture`. Each suite owns its scenario and assertions.
  `HomeLayoutTest` shares feed and invitation setup and checks heading
  counts, live regions and touch targets after scrolling.
  Navigation tests replace a sign-in while Home is visible, restore Search
  without starting Home, check reuse of unchanged saved stacks and verify
  that viewer events stop when the shell leaves the foreground.
  They also pop and reopen a detail in one frame and replace a player
  at the same stack depth, checking owner cleanup and fresh Compose state.
  The Account preview checks layout and pixels after system bars are
  redispatched. The Downloads tooltip capture waits for a stable held press.
- Native Home contrast and Favorites captures invalidate the window and
  wait up to five seconds for a nonuniform frame before measuring. Smart playlist
  previews check that Edit, Rename and Delete sit between the correct
  playlist headers and meet the minimum target size.
- Search tests follow Genres, People and Collections from a blank query
  into detail, restore the navigation state and check Back independently
  of Library. Collection controls share a row on tablets and stack at
  200% font scale on compact phones.
- Search and Library use `SearchLibraryShellFixture` for the navigation host
  and visible artwork checks. Search owns its IME and request gates, while
  Library drives refresh through `LibraryRefreshFixture`.
- `LocalNetworkTest` covers local names, split DNS, IPv4 and IPv6 boundaries
  and loopback. `LocalNetworkAccessTest` checks rationale, denial, explicit
  retry, dismissal and nonmodal access for restored sessions.
- Mobile login tests share `LoginFormFixture` for field and keyboard
  interactions and `LoginSessionFixture` for sign-in and restore behavior.
  `LoginStateFixture` supplies invalid server addresses and checks that
  diagnostics redact sensitive values without printing them on failure.
  Item, show and season tests share `DetailScreenFixture` and
  `DetailVisualFixture` for navigation, geometry and artwork captures.
  `DetailRequestTest` covers overlapping favorite and party actions, paging
  retries and late results after navigation or a same-user sign-in.
- `HomeViewModelFixture` covers the shared Home and Library load, refresh
  bursts, signed-out refreshes and stale party responses after a new sign-in.
  Design tests share rendering and contrast checks in `MarinerComponentFixture`
  and `MarinerContrastFixture`.
- Mobile Account tests use `AccountViewModelFixture` to exercise queued
  writes, superseded reads and late expiry after a new sign-in.
- Session fixtures share HTTP gates, immediate collectors and real DataStore
  setup. Tests interleave profile edits with successful and unauthorized
  restore responses and cancel sign-in after the encrypted write commits.
  A gated write queues expiry behind a replacement login to verify the
  generation check under the session lock. TV tests cover retained owners,
  deliberate rail focus and same-user sign-in during discovery, Home,
  Account and playback requests.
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
- `FilterListingFixture` runs the same delayed unauthorized responses for first pages,
  genre, library, person search and person name lookups against Browse,
  Favorites and person credits. Each case checks the replacement account
  survives and no expiry is dispatched.
- Browse tests retry the same cursor after a refresh interrupts paging and
  fails. Favorites tests cover removals finishing on either side of refresh
  and control when the server reads and delivers a page relative
  to removal. They check busy state, shifted offsets, totals and item order
  after late responses have drained.
- `DistinctPagesTest` counts key reads across 500 overlapping pages and checks
  that retries and removals can branch without changing published snapshots.
- TV Browse checks library names, counts and accessible category labels,
  independent library refresh and entry loading, duplicate
  first-page identities and cursor recovery after an interrupted append.
- TV shell tests check the Search field against the 5% top crop in both
  reading directions. TV Search previews cover a 960x540 title and people shelf, a suggestion
  with the full paging action inside the viewport, and Arabic at 200% with
  remote traversal between the field and Back.
- `core:api` tests shared paging with omitted offsets, duplicate rows,
  numeric overflow, partial season windows and people-only search results.
- M2 discovery tests cover browse cursor/offset paging and dedupe, season
  episode paging, refresh during an append, late expiry cleanup after an
  account change, search paging/query fencing/suggestion retry, stale 401
  after resubmitting the same search with surrounding spaces, detail and
  season error preservation, localized genre keys, scoped `Accept-Language`
  headers, shared `DestinationScopeStore` creation extras, isolated handles,
  saved-state round trips with uncomposed entries, popped or cleared state
  removal, and mobile/TV saved-state-aware destination owner retention across
  configuration changes, back stack/reset on sign-out/account switch, trailer
  links and accessibility semantics.
- Production-graph JVM/Robolectric shell smoke tests launch the real mobile
  and TV `MainActivity` instances with production Hilt DI and `hiltViewModel`
  lookups over shared `ShellFixtureServer`/`ShellWireFixtures` MockWebServer
  fixtures. The server tests cover early Home publication, cancellation
  and bounded event stream teardown. Search tests replace a sign-in during
  debounce and paging, including a late unauthorized response.
  These are JVM tests under Robolectric, not APK installation or
  device instrumentation; they exercise the production encrypted session path
  with the in-memory test Keystore and cover sign-in to Home, persisted-session
  restore, item detail/back and Activity recreation on compact phone and TV
  viewports, with no unexpected requests and protected-request auth assertions.
  Mobile session, navigation, detail and search journeys share
  `ProductionShellFixture`. Mobile system bar tests share the mobile shell
  harness and cover resolved
  theme background polarity against WCAG contrast (including mid-gray
  backgrounds and the white/black crossover), rendered status and navigation
  inset backgrounds and icon appearance across runtime theme transitions,
  configuration changes, RTL locale Activity recreation and sign-out reset,
  plus the API 24-25 opaque navigation bar fallback. Production mobile shell
  journeys also cover the five persistent destinations, tab switching with
  retained per-tab stacks and search query, back popping the active stack and
  returning Home, reselecting the active tab popping it to root, selected tab
  and retained state surviving Activity recreation, sign-out clearing retained
  stacks before the next sign-in, one shared `/home` request across Home and
  Library, and Library navigation into Favorites with back returning to the
  hub. Both form sign-ins wait for the signed-in Home tab and a single login
  request before checking for unexpected returns to login. Shell server waits drain
  Robolectric's paused main looper on each poll so pending theme boot,
  sign-out and event-stream continuations run under constrained CPU. Shared
  shell fixtures also serve show detail, season detail, paged season episodes,
  episode item detail, search results and suggestions, account stats, devices,
  sessions, theme catalog and existing empty Discovery breadth listings, plus
  publishable show, season, paged episode and item detail payloads for nested
  multi-season and missing-art production shell journeys, and account flows wait for
  those sections to settle before scrolling to sign-out so async layout growth
  cannot move the tapped control. Emulator instrumentation remains a separate
  later gate.
- Both login ViewModels use the same suspended address fixture to verify
  that typing and clearing win over a late restore. TV keyboard recovery
  checks share field, error and action bounds across reported and zero IME
  insets, RTL, enlarged text and remote HTTP warnings.
- Mobile screen tests cover Login/Home and M2 discovery loading, error, empty,
  loaded, refresh, paging, detail/show/season/search states, IME submit,
  remembered address, cleartext warning, stale account switch, navigation
  callbacks, accessibility semantics, large font and RTL behavior without
  hardcoded strings. Login coverage also includes production server-address
  validation without network calls, localized server-step errors before
  credentials, typed address/connection versus wrong-credential failure
  targets, focused editable server correction, atomic password clearing on
  normalized server changes, Done immediately after entering or clearing a
  password, deferred remembered-address edits, stale-step
  restoration, and system Back from credentials returning to server before
  native Back exits. Measured login geometry tests dispatch status-bar and
  IME insets at 360dp x 640dp and assert safe-bound scroll clipping, collapsed
  brand/heading chrome, username/password/submit bounds above the IME (with
  and without the remote HTTP warning), natural large-text scrolling, real
  97dp landscape usable-height typing and IME Next focus visibility with
  labels and margins, and clearing stale credential-only errors on Back and
  Change server while preserving server-targeted guidance. Search IME geometry
  tests cover compact landscape controls, RTL order, large type, portrait
  keyboard reachability, and one stable search composition keeping focus, text
  and selection through repeated IME threshold transitions. Search submission
  visibility tests cover both explicit paths (Search button and IME Search):
  valid submission dismisses the keyboard, reveals loading and then usable
  results without another Back through animated IME inset transitions at
  360x640dp 200 percent portrait, 640x360dp compact landscape and French
  phone; blank input keeps focus, selection, query and keyboard; the submitted
  query is retained for immediate re-edit; duplicate submits while loading do
  not issue another request; and compact landscape keyboard-open controls stay
  reachable before submission. Tests also submit in the same frame as an
  edit and release a button press after the automatic request starts.
  Mobile search lifecycle tests cover 300ms
  debounced typed queries cancelling earlier debounce, explicit submit
  bypassing debounce, duplicate submit and trailing-whitespace loading guards,
  immediate scope changes sending server movie/tv types without unsupported
  people types, people paging disabled, clear-query cancelling pending and
  in-flight work while keeping scope, stale query/scope/search/load-more
  responses fenced, client-side music filtering with honest hidden-page
  paging, All scope showing people immediately while filtered media pages on,
  opaque result identities per settled search while paging keeps identity,
  suggestion clicks cancelling debounce, retry preserving scope, source
  presentation states, visible-result counts and account reset. Search screen
  tests cover the clear-query control, scope chip selection and large-text
  scope menu, live-region result announcements, artwork-first result hierarchy,
  people rows with and without person destinations, people-only, tab-empty,
  filtered-empty, empty, error/retry, paging footer, duplicate-safe keys,
  clear-and-new-query scroll reset, state restoration of scroll for the same
  opaque identity and localized Arabic RTL behavior. Search geometry tests
  cover phone portrait two-column result bounds, compact phone long-name
  wrapping, full-shell compact landscape with status/navigation/IME insets
  keeping field, submit and scope above the keyboard, compact landscape with
  suggestion and closed keyboard showing a readable selectable first result
  while hiding redundant media headings, wide tablet rail, compact intrinsic
  submit and multi-column grid bounds, and RTL Arabic at 200 percent text using
  the accessible horizontal result card, scope menu and wrapping titles. Search
  artwork tests cover lazy bounded
  poster Card requests, Backdrop-only fallback, missing-art Port Light without
  requests, and lazy Avatar headshots with bounded scrolling. Search preview
  tests render populated phone and people scope, discovery, empty, error,
  compact landscape with insets and IME and with suggestion, tablet portrait
  and landscape, long names, missing art, and Arabic RTL at 200 percent text to
  `app-mobile/build/outputs/search-previews`. Production shell smoke tests
  cover search query typing, scoped server requests, opening item detail and
  returning by Back, tab switches retaining query, scope, results and scroll
  without repeating settled requests, and people scope hiding media and paging.
  Additional login tests cover normalized effective remote HTTP warning
  addresses without query or secret leakage on both steps, normalized
  credentials summaries that never echo invalid input, redacted state
  diagnostics, local-host warning exemption, non-repeating first-step heading,
  and muted prompt contrast in dark and light themes.
- TV navigation tests restore all four rail stacks, pop and immediately
  reopen a detail, and check that signing back into the same account clears
  Search and restores focus correctly across Activity recreation.
  Reopening a show in the same frame clears stale season focus while
  preserving deliberate rail focus and the inactive Search stack.
  English and RTL shell tests move focus briefly to the rail during a
  detail transition. Play must receive focus, Down must enter the reading
  area and one Back must restore the Home Details action.
- TV Search tests cover Down at the last result, movement to People and
  Load more, and Back from both a result and the deliberately focused rail.
- TV Search and Account use the same horizontal focus handling. Tests
  navigate toward the rail through previous choices and restore Library
  focus after paging errors and duplicate-only final pages.
  Mobile People, Genres and Account tests cover tablet columns, enlarged
  text, grouped choices and distinct Arabic cancel and revoke actions.
- TV Account remote tests cover horizontal movement, focus during saves
  and a delayed theme error while the navigation rail has focus. Mobile
  Party tests cover sync status, Arabic text, paused controls and keyboard
  access to lobby retry on short screens.
- Mobile preferences and tour checks cover German and Arabic at 200 percent,
  tablet content bounds, disabled slider semantics and scrolling to retry.
  Playback and subtitle tests replace a login during progress and expiry.
  `ViewerCoordinatorFixture` records stream attempts and event IDs for
  reconnect and invalidation tests. Viewer event tests reject a delayed
  401 and reopen the stream after a same-account sign-in.
- Mobile tests replace a sign-in during download restore, transfer, cleanup,
  options and actions, and during Party discovery, lobby, live and leave
  requests. A late authorization failure must preserve the new session.
- `DownloadsScreenFixture` hosts mobile Downloads and options controls.
  `DownloadsShellFixture` shares navigation, font scaling and accessible
  action labels across layout and preview tests.
- Home tests compare Libraries bounds across a profile edit and delayed
  party refresh. They check that a cancelled refresh keeps the last known
  room and a confirmed empty response removes it.
- Downloads lifecycle tests check that a repeat sign-in hides old rows
  during cleanup, initial display starts one sync and a restart during
  that sync schedules another refresh.
  Download Options tests delay the first local snapshot and complete a
  submission after cleanup to check that stale results stay hidden.
- Mobile Downloads tests cover the compact offline library from actual mapped
  rows while preserving loading, empty, error/retry, loaded summary, concise
  summary rows, progress percent and accessible labels, one status indicator,
  waiting and failure information, busy, details expansion, full metadata
  including subtitle track, HDR, delivered mode, progress and device, delete
  confirmation, inline refresh/action error and pending deletion behavior plus
  localized Arabic RTL large text and server-versus-local cancel and retry
  labels. Geometry tests cover phone portrait row, refined artwork tile and
  action bounds, compact landscape full-shell first row and action reachability
  inside status, navigation and rail insets, wide tablet rail and two-column
  row bounds, and Arabic RTL at 200 percent text wrapping titles and keeping
  action pills unclipped inside row bounds. Lazy artwork tests render 60 mapped
  rows, verify bounded initial composition, scroll to a distant row while
  keeping composition bounded, keep the Port Light placeholder on every
  composed tile and assert zero artwork fetches with a configured failing
  loader. Preview tests render production-faithful populated phone, mixed
  progress phone, phone details, empty, error, pending deletion, compact
  landscape with insets, tablet portrait, wide tablet and Arabic RTL at 200
  percent text full-shell screens to
  `app-mobile/build/outputs/downloads-previews`. Preview capture scans every
  rendered pixel for distinct colors and populated 3x3 regions with no retry
  loop, keeps the wide-tablet threshold at 8, and asserts populated rows and
  displayed 48dp actions are fully visible and rendered; state previews verify
  rendered state panels and retry controls. Navigation tests cover
  Downloads tab stack retention across tab switches, reselect-to-root, Back and
  sign-out clearing; the existing M4 view-model tests retain polling, action
  races, pending purge, account isolation and offline playback coverage.
- Mobile Home layout tests cover media-section order and leading-section
  selection, wide Continue watching cards, Watch together spotlight/invitation
  and Libraries placement (including split Recently added rows), the title and
  visible Refresh action without duplicate masthead controls or the removed
  More sheet, disabled Refresh while loading or refreshing, compact/landscape
  reachability of complete cards and next sections, error/empty
  retry/Downloads recovery, maintenance/refresh feedback and scroll anchoring,
  tablet max-width centering, RTL/large-font behavior, bounded library covers,
  lazy recent rows, feed scroll restoration and duplicate-id key stability.
  Sparse feed tests use real `HomeResponse` fixtures through
  `HomeContentMapper` to cover localized libraries-only highlights guidance
  with positive item counts, clickable covers, refresh and maintenance
  dismiss, Arabic guidance, active party without claiming nothing to watch,
  positive item counts with an active party, and portrait party with library
  covers. Mobile Home spotlight tests cover playable resume, then up next, then
  featured selection with ineligible skips, promoted-card rail filtering,
  remaining-minute rounding, mapper overview/duration/playability and library
  cover preservation, resume/Play and Details callbacks against existing
  routes, overview and primary Details for featured shows, More to discover
  rails, single artwork loading for promoted cards, and responsive compact
  spacing fitted to measured content height, and measured long-title
  typography plus art fitting that keeps a full long title and 48dp Resume and
  Details actions inside the first viewport at 360x640dp normal scale while
  preserving a cinematic backdrop. Home contrast regression tests render the
  real Home spotlight, featured-show primary Details, party start and loading,
  disabled accent capsule and Arabic RTL 200 percent actions across embedded
  dark/light, production server dark/light, low-contrast custom dark and bright
  custom light themes, asserting rendered text contrast at least 4.5:1, Play,
  Together and Info leading-icon contrast at least 3:1, and resolved brand
  surfaces, with measurement artifacts written beside the previews. Home
  artwork tests use the real
  bounded image loader with delayed success to prove the ambient tint and
  visible stage art share one fetch and decode, and that path or namespace
  changes clear stale tint until replacement artwork succeeds. RTL canvas
  regression tests capture rendered pixels to prove hero, card and refresh
  progress fill and travel mirror in Arabic RTL. Mobile Home geometry tests cover 411x891dp and
  320x568dp compact portrait bounds and 48dp actions, 960x600dp wide tablet
  bounded hero columns with wider poster and library rails, 891x411dp compact
  landscape stage height and scrollable controls, compact hero metric
  spacing/art fitting, and Arabic RTL at 200 percent text on compact phone and
  wide tablet with stacked actions and reachable shelves. Full-shell geometry
  tests host Home inside `DiscoveryShell` with 24dp status and navigation
  insets on 640x360dp compact landscape to measure Resume and Details fully
  above the navigation inset while retaining a cinematic backdrop, RTL 200
  percent natural scroll with insets, and libraries-only full-shell guidance,
  covers, refresh and maintenance reachability. Home iOS-fidelity regressions
  cover full-shell photo bleed behind the status bar with safe masthead
  controls and artwork-only status pixels, 212dp wide Continue Watching and Up
  next cards with visible adjacent content, real rounded-up remaining time in
  rail metadata, independent 48dp Play or Resume affordances only for
  playable cards, Arabic RTL 200 percent long-title actions and wide rail
  bounds at 360x640dp, and light-theme top scrim luminance for dark status bar
  icons over bright artwork, and scrolled light-theme and dark-theme status
  strips keeping icon contrast over both bright and dark rail artwork.
  Full-shell previews with the same local photographic fixture and multi-item
  feed at 360x640dp, 411x891dp and tablet 600x960dp render to
  `app-mobile/build/outputs/home-previews`, and Home preview tests use a
  deterministic fail-closed visible-artwork barrier without sleep or
  self-generated requests that requires every visible expected path and its
  exact rendition to be rendered by the UI. Mobile Home preview tests render
  Home screens inside the full shell with system insets at compact phone,
  small phone, compact
  landscape, tablet portrait and landscape, scrolled shelves, Arabic RTL at
  200 percent text, missing-art fallback, libraries-only guidance, active party
  with empty media guidance, an episode hero with remaining time and a long
  title, and compact landscape full shell with insets, plus compact Search and
  tall Account destinations with long localized labels, to
  `app-mobile/build/outputs/home-previews`, including production server dark
  and light contrast-safe hero previews, the 360x640dp normal-scale long-title
  hero, Arabic RTL 200 percent actions and the adaptive 200 percent selected
  title with its Downloads tooltip captured separately; preview tests read
  local-only validation photos when present and fall back to deterministic
  generated artwork, and write geometry and rendered-contrast measurements
  beside the previews. Adaptive navigation geometry tests verify the 200
  percent tooltip sits above the selected title row using on-screen popup
  bounds.
  Mobile item detail tests cover the immersive hero presentation and preserved
  behavior: the loaded hero renders hero metadata, primary Play and every
  Download, Subtitles, Favorite, Add to collection and Watch together callback,
  favorite and party busy/errors stay localized and accessible, rating
  capability hiding applies to the hero metadata line, repeated loads for the
  same item issue no second request, and backdrop and poster each fetch once
  (including a shared path pair). A poster-only movie served by MockWebServer
  exercises the scoped client and loader and checks pixels in both hero
  regions with one image request. Item detail geometry tests cover 411x891dp
  and 320x568dp compact portrait bounds and 48dp actions, breathing backdrop
  height, balanced three-column action rows, 960x600dp wide tablet side-by-side
  identity and actions with a bounded reading column, 891x411dp compact
  landscape side-by-side stage, long titles, large text full-width full-label
  action rows, Arabic RTL at 200 percent text, and a 640x360dp compact
  landscape full shell with status and navigation insets where the inset-safe
  scrimmed Back control sits over art, no generic title bar appears initially
  and compact title chrome appears after scrolling. Production shell tests
  verify the real mobile activity keeps the detail title and primary Play
  action in the first viewport on wide tablet and compact landscape shell
  layouts with one item request. Item detail preview tests render populated
  synthetic-art screens inside the full shell (bottom tabs on phones, rail on
  tablets and compact landscape) with system insets across movie, episode,
  scrolled sections with compact title chrome, tablet portrait and landscape,
  891x411dp and 640x360dp compact landscape, missing art, long title and
  Arabic RTL at 200 percent on phone and tablet to
  `app-mobile/build/outputs/item-detail-previews`.
  `DetailCreditsTest` checks person identity, lazy headshots, independent
  cast and crew expansion, and scroll restoration after visiting a person.
  Its compact phone and 200% Arabic tablet captures are under
  `app-mobile/build/outputs/credit-previews`. Navigation tests restore a
  person over an episode on Home, Search and Library and verify Back.
  Mobile show and season detail tests cover the redesigned series surfaces and
  preserved behavior: show detail keeps the Add to collection callback, sorted
  season selection, overview, genres, details, cast, crew, companies and
  trailers, shows localized empty-season guidance and Port Light fallback, and
  renders duplicate seasons without lazy key collisions; season detail keeps
  paginated episode loading, empty and inline episode/load-more errors, Load
  more paging and duplicate episode keys while rendering episode artwork
  metadata, overviews and opening episode detail. Mapper tests cover season
  overview/artwork, parent show identity, season number/year and episode
  artwork/metadata from existing `ShowDetail`, `SeasonDetail` and `MediaItem`
  fields without contract changes, plus `showRatingText` suppression. Stable
  key tests cover identity keys across insertions, an explicit occurrence
  suffix on every item, delimiter-bearing ids, reordered insertion, duplicates,
  grouped season rows and large season lists, and
  a 60-season show test proves lazy rows bound composed items and poster loads
  while still reaching the last season. Show and season geometry tests cover
  411x891dp and 320x568dp compact portrait bounds, breathing backdrop height,
  48dp Back and actions, first-viewport season and episode navigation headers
  and rows, 960x600dp wide tablet bounded columns with side-by-side show
  actions and a two-column season grid, 891x411dp compact landscape, long
  titles, large text and Arabic RTL at 200 percent stacked identity/actions
  and full-width episode artwork, and a 640x360dp compact landscape full shell
  with 24dp status and navigation insets where Back clears the status inset,
  the rail stays visible, the first season card and episode row title plus
  48dp target fit inside the safe initial viewport before scrolling, and large
  text still scrolls naturally with artwork preserved. Production shell tests
  cover the real mobile activity navigating Home to show detail to season
  detail to episode detail and Back with one request per destination and
  restored stacks, plus wide tablet and compact landscape show detail
  first-viewport title, action, Back and rail bounds. Show and season preview
  tests render populated synthetic-art full-shell screens (bottom tabs on
  phones, rail on tablets and compact landscape) with system insets across
  phone portrait, scrolled seasons/episodes, tablet portrait and landscape,
  891x411dp and 640x360dp compact landscape, missing art, long titles and
  Arabic RTL at 200 percent on phone and tablet to
  `app-mobile/build/outputs/show-detail-previews` and
  `app-mobile/build/outputs/season-detail-previews`, asserting compact
  first-card and first-episode visible geometry before capturing.
  Mobile navigation shell tests cover the five destinations, the native compact
  bottom bar below 600dp and persistent rail at 600dp and above, destination
  selection, full labels when measured to fit and accessible icon-only labels
  with a visible localized selected destination title and long-press tooltips
  when localized or large type labels do not fit, title updates and 48dp
  targets across all five tabs, RTL bounds, compact landscape rail reachability
  and hidden navigation during immersive playback and live parties.
  Navigation visual-finish tests verify the floating capsule bottom surface and
  rail, the capsule silhouette of both the bar and its selected tab, and rendered tones with
  clear selected/unselected channel separation, deliberate highlight breathing
  room inside the surface, full icon-and-label selection bounds on a 411dp
  phone, default 360dp adaptive icon-only selection with visible selected title,
  tooltip and 48dp targets, compact 200 percent selected title height,
  destination order, distinct selected glyph resources, and that reduced motion
  snaps the selection transition while the default transition remains
  restrained. Navigation contrast tests render the full shell across embedded
  dark/light, production server dark/light and low-contrast custom dark and
  bright custom light themes, asserting rendered selected and unselected label
  contrast at least 4.5:1 on full-label 411dp phones, icon contrast at least
  3:1, tonal background resolution and RTL 200 percent selected-title contrast.
  Navigation shell preview tests render the genuine full shell for Home,
  Search, Account and Downloads with local-only photographic fixtures at
  360x640, 411x891, Arabic RTL 200 percent and 600x960 tablet, including
  production server dark and light themes, to
  `app-mobile/build/outputs/navigation-previews`; each destination awaits the
  visible-only artwork barrier for its exact expected paths and renditions,
  excluding demonstrably offscreen or disposed prefetch and prior destinations,
  captures scan every rendered pixel for distinct colors and populated 3x3
  regions with no retry loop, and write to `NAVIGATION_EVIDENCE_DIR` when set
  for before/after validation evidence.
  Library hub tests cover every discovery entry and callback, library
  cover cards, bounded cover requests that load only visible libraries instead
  of every mapped path, single Backdrop loads for shared cover paths, missing
  artwork without artwork requests, loading/refreshing disabled Refresh with
  inline refresh retry, dynamic header refresh progress then failure at the top
  and while scrolled with retained grid anchor, single refresh callback per
  header or retry action, live-region error and progress semantics without
  hidden progress, reselect-token scroll-to-top, error retry retaining Discover
  entries, empty state refresh and Arabic landscape large type.
  Library geometry tests host the hub in the full `DiscoveryShell` with 24dp
  status and navigation insets and cover compact phone portrait safe bounds
  and 48dp targets, compact landscape 640x360 where the masthead, first cover
  and Discover target stay clear of the rail and insets, dynamic header refresh
  failure in compact landscape and Arabic RTL at 200 percent keeping progress,
  error and retry visible above the retained scrolled grid and inside safe
  bounds, wide tablet 960x600 three-column cover and Discover grids with the
  persistent rail, Arabic RTL at 200 percent text keeping one readable column
  on phone without clipped long names and multiple cover columns with visible
  metadata on wide tablet, mirrored RTL Discover column order, and long names
  wrapping inside compact 320dp card bounds. Library contrast tests check the semantic overlay-scrim
  and on-media token pair for both embedded themes over white and black
  artwork, confirm the protective scrim moves higher for multi-line and large
  text, and render
  long normal and 200 percent titles plus metadata over the bright white
  artwork fixture to assert every rendered text row meets 4.5:1.
  Library preview tests render populated synthetic artwork full-shell screens
  to `app-mobile/build/outputs/library-previews`: phone portrait, scrolled
  Discover, compact landscape 640x360 with insets, tablet portrait and wide
  tablet landscape, Arabic RTL at 200 percent text on phone and wide tablet,
  missing-art Port Light fallback, long names, bright white long names, sparse
  single-library and empty libraries states. Production shell tests navigate the real mobile activity
  from Library to Browse and every discovery destination with Back returning
  to the hub, confirm no duplicate Home load or eager artwork fetch, and
  measure wide tablet rail-safe library cover and Discover bounds.
  Mobile Library Browse tests share one shell fixture for layout, individual
  failures and combined recovery transitions across the same device sizes.
  Layout tests cover the adaptive lazy poster grid and list
  rows: phone portrait three-column dense bounds, compact phone long-title
  wrapping inside cards, compact landscape 640x360 with status and navigation
  insets measuring the unified single-row header height, the readable first
  result title bounds and the first selectable card above the navigation
  inset, tablet portrait and wide tablet landscape multi-column bounds, RTL
  Arabic at 200 percent text using accessible horizontal cards with wrapped
  titles, list layout rows opening entries, saved-state grid scroll
  restoration, dynamic refresh and paging failure visibility with the compact
  operation label, accessible full failure guidance and 48dp retry fully
  visible without scrolling in grid, list, compact landscape and Arabic RTL
  at 200 percent while preserving scroll anchors, active filter and sort state
  and separate refresh/load-more callbacks, simultaneous compact refresh and
  load-more recovery transitions on 360dp English and Arabic at 200 percent
  and compact landscape keeping both distinct 48dp retry targets reachable
  without scroll with retained media space, and mutually exclusive radio
  semantics for the layout toggle. Bounded artwork
  tests cover lazy poster Card requests with
  indexed scrolling on a 40-entry library, Backdrop-only rendition fallback
  and missing-art Port Light without requests. Browse request lifecycle tests
  cover large-library first-page bounds, repeated loads, overlapping load-more
  taps, refresh while refreshing and retry while reloading issuing no
  duplicate page requests, and failed load-more retry at the failed offset and
  refresh retry at offset zero with preserved query, layout and single requests.
  `BrowsePreviewFixture` shares the geometry host, checks the status inset
  and waits for visible, UI-requested artwork after scrolling.
  Browse preview tests render full-shell 360dp and
  411dp phone, scrolled phone, compact landscape with insets, tablet portrait
  and landscape, list mode, active filters and sort, long titles, missing art,
  grid and list refresh and paging failure feedback, simultaneous compact
  refresh and load-more failures in grid and list for 360dp English and
  Arabic at 200 percent and compact landscape, deep list refresh recovery,
  and Arabic RTL at 200 percent text to
  `app-mobile/build/outputs/browse-previews` using local-only validation
  photos when present (falling back to synthetic fixtures) with distinct art
  assigned across all twelve tablet tiles. Capture guards scan the actual
  bitmap for distinct colors and populated 3x3 regions instead of sparse
  samples, and failure previews verify the rendered concise labels, full
  accessible failure text, rendered media space and both distinct clickable
  retry targets at least 48dp in both dimensions fully inside the capture.
  Production shell tests open a
  populated Browse page, open item detail and return by Back, switch tabs and
  recreate the Activity with no duplicate browse request, and existing browse
  screen tests keep every refresh, paging, empty, error, retry and detail
  action reachable along with the filter and sort sheets.
  Multi-tab navigation view-model and owner tests cover
  retained per-tab stacks, reselect-to-root tokens, Back semantics, saved-state
  round trips, tab-scoped duplicate routes with independent owners and saved
  state, popping one tab scope without disposing the other, immediate legacy
  migration recreation, account isolation across both tabs and per-tab state
  retention with one shared Home load. These are Robolectric Compose tests of
  reachability in the JVM test harness, not installed-device layout, touch,
  TalkBack or physical-device checks; manual installed checks remain in
  `docs/release.md`.
- Picture-in-picture tests cover playing-state eligibility, explicit entry,
  expansion and cleanup. Check real window transitions per `docs/release.md`.
- Music queue tests cover loaded page order, repeated and missing tracks,
  choosing a starting occurrence, bounded transport, paused and background
  endings, replay, stale callbacks, Back, cold restoration and sign-out.
- Mobile mini-player tests cover explicit minimize, keyboard focus, large RTL
  text above the tabs, tablet navigation, restoration over another tab,
  replacement and expiry, single launch and progress ownership, HLS parking,
  countdown cancellation and delayed next-up offers.
- Mobile playback controls share a virtual clock, recording accessibility
  manager and lifecycle host across input, lifecycle, layout, media contrast,
  immersive playback and settings navigation tests. Both the standalone host
  and production activity check system bar visibility and icon appearance.
- M3 playback tests cover planner/progress/state-machine rules, Media3 source
  and OkHttp data-source scoping/Range/redirect behavior, Media3 subtitle role
  and selection flag mapping through the boundary including hearing-impaired
  `ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND` and default tracks, API playback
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
  mode/error mapping, player screen states, tap-to-toggle visibility, ten-second
  seeks, direct subtitle selection and split-clock geometry in RTL/large-font
  layouts.
- The OpenAPI 0.6.0 manifest covers 100 endpoints and 104 DTOs. Personal list
  tests exercise legacy arrays, complete multi-page responses and malformed,
  repeated or failed continuations before download reconciliation. TV sign-in
  tests cover public code display, address-only QR pixels and margins on both
  store flavors, polling delays, retries, expiry, cancellation
  and password fallback. Mobile Account tests exercise code decisions, global
  sign-out confirmation and cleanup across viewer changes. Episode navigation
  tests check one shared forward lookup, no history reads before visibility,
  batched progress, legacy fallback and stale responses. Watched actions cover
  revision conflicts, queued offline work, late saves during Back and expired
  sessions. Playback tests
  cover one launch across HLS reader changes, uncertain writes, explicit
  replay, stale saves, viewer changes and missing legacy routes. Offline
  tests block an upload while playback finishes, reopen Room, retry the same
  mutation and check conflicts, account changes and purge. Home tests exclude
  completed or invalid downloads and preserve server results. Party tests
  deliver a pause between snapshot and subscription and race recovery with
  newer events. During reconnect, both a control conflict and a lost response
  must trigger a fresh room read without repeating the control. A late failure
  after the room ends must not restart recovery. Transport tests cancel after
  headers before caller resumption.
- `LocalMediaExtractorsTest` uses a generated fragmented MP4 to exercise
  Media3 duration and seeking past the first fragment. Progress tests check
  that positions without a duration remain local and that a measured update
  at the same position can sync.
- `DownloadExpiryTest` checks server timestamps in seconds against the device
  clock in milliseconds. It covers the last valid millisecond, the expiry
  boundary, unlimited lifetime, displayed dates and recovery on refresh.
  Downloads tests also advance a controlled clock while the list is visible,
  hidden or replaced, and check stale Play errors for missing and expired files.
- TV Home tests distinguish a library with no highlights from a server with
  no libraries. Focus tests cover the first shelf preview and returning
  to the lead item. A gated Card fetch checks the rendered stage before and
  after same-path session replacement. Preview tests check exact hero and
  shelf renditions and request counts across focus moves.
  Edge tests check years and watched percentages within
  partially visible cards after horizontal navigation in both directions.
  Preview captures include a focused card with artwork,
  missing artwork and Arabic text at 150% scale.
  Playback tests delay the final save past Back and verify
  that Home refreshes once for the current viewer and preserves focus.
- `DownloadOptionsScreenTest` verifies that the prepared and original labels
  and their checked states share an Android accessibility node. It changes
  the selection through both platform and Compose actions. A 360dp phone
  test checks that Start download stays visible as the format list scrolls
  and that a single quality and format fit above it without clipping.
- `OriginalDownloadGatewayTest` checks original selection against fresh options,
  local cancellation, retry and deletion, and preservation across empty and
  competing server preparation lists.
- M4 offline tests cover download API/media requests, Room v1->v2->v3->v4->v5 migration
  and local resume state, atomic staging/commit/containment, purge/delete
  markers and no-resurrection, single-copy-preserving multi-rendition sync,
  WorkManager unique work/worker execution/ownership/revocation/cancellation,
  scoped streaming transport/Range/206 validation/retry/error mapping, response
  user-ID validation, local-only sign-out/expiry purge ordering and maintenance
  notices, Downloads polling/actions/pending-purge state publication and
  no-clobber races/options honesty/error/expiry metadata, zero-network local
  playback/resume persistence, connected retries and fallback, plus
  accessibility/RTL/large-font screen tests. Transport tests cancel before
  call registration, during open and after partial staging. They check file
  cleanup, source reuse, unrelated calls and genuine timeout handling.
  `OfflineRepositoryFixture` and `DownloadWorkerFixtures` share Room, file,
  account and worker setup. Tests interleave retries, late progress, restore
  and purge with active transfers, including purge after rename but before
  publication and session expiry during remote deletion.
- Artwork tests replace a login without changing account fields and check
  that profile edits preserve decoded images. TV tests additionally check
  pending fetch cancellation. Both shells check notice subscriptions and
  theme callback counts. Mobile checks that onboarding and preferences
  start once per foreground interval.
  Mobile offline tests share server setup and cleanup across gateway and
  file transfer cases, retaining blocked reads and bounded cancellation.
- `PlaybackViewModelFixture` shares mobile player setup, HDR metadata and
  checks for failure, expiry and cleanup. Recovery tests control when a
  delayed HLS start returns and verify which reader gets released.
  `PlaybackScreenFixture` hosts the Compose player, records actions and
  applies state transitions for controls, settings and extras tests.
- Shared engine tests drive play, pause and seek through an attached
  ExoPlayer and check surface and timeline cleanup after release.
  Injected preparation failures and cancellations verify release counts,
  propagation of the original error and survival of a replacement player.
  Mobile engine tests exercise ExoPlayer and Activity lifecycle boundaries
  under Robolectric, including surface replacement and a stop during source
  resolution. Shared `core:playback` tests stall collectors to check
  overflow, terminal failure counts,
  independent delivery and queue clearing on release.
- Mobile HLS tests deliver a late reader after account replacement with the
  same server session ID. An immediate retry from a failure observer checks
  which reader gets deleted and when the replacement engine is released.
  Native trickplay bitmap tests use the framework
  `Application` so they cannot initialize the production graph before a
  system-bar test launches `MainActivity` in the same Robolectric sandbox.
- M5 player-extras tests cover subtitle API/preview bounds/tolerant trickplay
  frames/missing_since, selection/VTT overlay timing at direct/HLS/reanchor
  offsets, forced/off/auto semantics, background discovery, queued burn-in
  selections, clearing a burned-in track while ready or preparing, stale-401
  fencing, late preview success and 401 after another search, management
  refresh ordering, account changes during mutations and retained lifecycle
  background cleanup, markers/chapters/skip windows/polling, trickplay
  manifest/sprite polling/self-heal/bounded content-type/dimension decode/cache
  reuse, next-up timeout/retry/missing guard/context/navigation, subtitle
  search/preview/download/delete states, scoped VTT/sprite fetch bounds and
  error mappings, offline/local extras skip and accessibility/RTL/large-font
  screen tests.
- Party tests share lobby setup and pause discovery refreshes to exercise
  concurrent requests and account switches. `PartyLiveViewModelFixture`
  drives playback readiness, stream failure, late resync, cancelled playlist
  and old engine callbacks across replacement attempts. `PartyLiveScreenFixture`
  shares the live screen host across interaction suites.
- M6 party/live tests cover party endpoints/DTOs/204/401/404/409 and the M6
  pinned 0.4.3 manifest snapshot (46 endpoints / 66 DTOs), single authoritative SSE parser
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
- Discovery request tests sign the same user back in while preview expiry,
  rename, create-then-add, listing requests and favorite removals are pending.
  `ListingViewModelFixture` shares paging setup across listing tests.
  Collection tests also
  interrupt pagination and refresh during writes.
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
- M9 preferences/playback tests cover the manifest snapshot,
  locale boot script parsing/bounds/content-type/errors, preference
  repository defaults/clamp/malformed/account fence/load failure/coalesced
  optimistic writes/rollback/reset/submit races/applied mismatch/401,
  same-user sign-in during initialization, stale reset snapshots, queued
  writes and tour completion across an account switch,
  Preferences screen controls/options/bounds/disabled wait/reset/unknown rows/
  selected-radio/slider focus/RTL/large-font, locale resolution profile ->
  device -> server default -> English/cold launch persistence/sign-out reset/
  Activity recreate/RTL/Accept-Language/Home metadata refresh, Home hidden/
  loading invalidation drain, next-up countdown/auto-play/background fencing/
  lifecycle-gated finish routes/replay re-offer/dismiss/account switches,
  finish home/details/stay, cancellation of an in-flight next-up request
  before foreground retry, competing resume and restart taps, resume thresholds,
  background recovery/preference change/offline/retry current position after
  HLS/reanchor failures, default volume standard/party clamp and active
  update, subtitle auto-selection without production device fallback/ISO
  639-1/639-2 normalization/foreign audio/manual override/forced behavior, and
  locale-restored test hygiene.
- M10 TV tests cover the 0.4.3 manifest at that milestone,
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
  refresh focus retention and stable geometry in hero and no-hero layouts
  through repeated Center, loading semantics, success and failure announcements,
  deliberate focus clear outside loading, header disposal and user navigation
  during Refresh without focus stealing, focus target stability across loading
  semantics, background
  updates, removed pending-target
  invalidation, delayed pending Home focus requests dropped after deliberate
  rail navigation, identity-driven rail return to lower shelves in LTR and RTL,
  reordered offscreen shelf restoration, reorder and removal fallback after
  rail entry, pending rail reentry cancelled without stealing focus, queued
  rapid D-pad moves into uncomposed shelves, horizontal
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
  actions remain scrollable. `TvLoginFormFixture` shares keyboard and Back
  journeys. Restoration tests verify that Change Server returns focus to the
  address field and that the password is cleared. TV sign-in tests send ordered
  hardware key events and IME commits directly to the focused Compose view.
  Enter and Done follow in the same UI turn. The tests compare the submitted
  value in memory without including it in assertion output. Deferred TV surfaces are
  not tested because unimplemented;
  physical-device remote focus and bounded poster request evidence remain
  manual sign-off checks in `docs/release.md`.
- TV media card tests cover shared artwork-first Home shelf, Browse entries
  and Browse library card geometry with real measured Compose bounds: short
  and long titles keep aligned card heights and widths, titles bound to two
  lines with ellipsis, metadata stays readable with legible contrast and uses
  adaptive width allocation so a narrow year leaves room for full duration and
  watched metadata, measured text slots cover nonlinear font scaling, the full
  untruncated title stays in accessible text and open label, detail activation
  and progress semantics remain intact, idle borders stay removed while the
  Port Light focus ring follows focus without resizing or reflowing cards, and
  TV Home shelf cards keep that single ring on artwork alone with captions
  outside, first and last metadata glyphs clear of the ring, and clear breathing
  space between year and runtime in LTR and RTL. 150% and 200% text plus RTL
  Arabic layouts stay inside cards and the
  960x540dp viewport. Preview tests render populated short and long title
  screens at normal, 150% and 200% text (plus RTL at 150% and 200%) to
  `app-tv/build/outputs/tv-media-card-previews`.
- TV cinematic Home tests cover `/home` spotlight selection priority
  (playable Continue watching with progress, playable Up next, eligible
  Featured show or playable item), promoted-card removal from its source shelf,
  concise metadata and remaining-minute rounding, backdrop-first single hero
  artwork requests, Resume/Play and Details callbacks and route wiring,
  deterministic D-pad traversal between hero actions, shelves and Refresh in
  LTR and RTL, hero and shelf focus identity across detail/playback Back
  simulation, rail return, reorder/removal and saveable recreation, refresh
  focus retention through background spotlight and notice updates, delayed
  Refresh focus stability with Loading state semantics under remote keyboard
  input mode, single focus target and ring stability across remote Center key
  down/up and repeat activation blocked while busy, success and failure focus
  retention, detail back with
  transient rail fallback restoring exact hero details, removed hero-primary
  fallback to Details, delayed Home data never stealing deliberate rail focus,
  lazy bounded spotlight feeds, reduced-motion focus ring rendering,
  missing-art Port Light fallback, and responsive 10-foot token selection.
  Settled shell geometry tests use the 1280x720 TV density (w962dp-h541dp,
  213dpi with a 30% pivot bring-into-view outer spec) and cover LTR, LTR 150%,
  RTL 150%, compact 960x540 and long-title states: focused hero action and
  quiet account icon/name identity with localized full signed-in description,
  Refresh, source, title and metadata chrome stay inside the 5% safe frame,
  the first shelf stays inside safe edges with no orphan next-heading sliver,
  first-shelf focus does not scroll the hero and Up restores the top safe
  frame, and long titles stay bounded with full semantics. Actual-shell D-pad
  safe geometry tests cover four rows in LTR and RTL 150%, downward and upward
  traversal, horizontal moves across first and lower shelves, Back and rail
  reentry, final-shelf reach, single and repeated Down at the final shelf under
  remote keyboard input mode in LTR and RTL (keeping the card and scroll bounds
  fixed while the rail stays collapsed and unfocused), and the refresh failure
  notice, asserting focused
  card, title, metadata, focus ring bounds and shelf headings stay inside the 5%
  safe crop with unchanged hero and first-shelf geometry. A settled 1280x720
  TV-density shell regression follows the real Down, Down key sequence onto the
  second shelf and asserts hero controls are completely offscreen or fully
  readable, previous and focused shelf headings stay intact, and the focused
  card, metadata and ring remain in the 5% safe crop. A standard 1280x720dp
  shell regression traverses every lower shelf and asserts the focused heading,
  card, metadata and ring stay in the 5% safe crop while previous headings,
  cards and metadata are completely cleared, alongside the compact, RTL and
  large-text shell cases. Accessibility absolute-end tests scroll through list
  semantics for no-shelf, one-shelf, sparse lower-shelf, taller final-shelf and
  multi-shelf feeds, asserting real content stays visible, the final heading,
  card and ring remain inside the safe crop, and previous controls, headings,
  cards and metadata are cleared. Pure scroll-distance tests cover bottom
  overflow, top recovery, stable same-row moves, oversized targets, invalid
  input, safe shelf detection, effective lower-shelf spacing, floor rounding,
  measured final-shelf trailing insets and deliberate lower-shelf landing
  offsets. Installed-defect regression tests use bright artwork and the
  1280x720 213dpi shell to assert long hero title background contrast,
  focused Refresh ring contrast of at least 3:1 and readable Loading text of
  at least 4.5:1 through completion and failure, one closely fitted round or
  capsule backdrop with stable action geometry and no second frame or outer
  ring, plus error, long-title, large-text and RTL combinations where the
  lower shelf heading stays whole inside the 5% safe frame or below the fold
  at rest and remains reachable when traversed.
  Progress-card regression tests at Arabic RTL 150% cover all four watched
  percentages without ellipsis, unchanged body-medium font sizing, complete
  year and percentage accessibility state descriptions, focused card metadata
  inside the artwork ring safe frame, measured next-shelf spacing without a
  dead gap, and safe D-pad down/up landing and restoration. TV edge geometry
  regression tests inspect platform accessibility bounds at Arabic RTL 150%
  and assert peeking card interactive targets match their visible labelled art
  and never cross the horizontal safe edges while decorative vertical and
  horizontal artwork peeks remain, focused last-card activation lands fully
  safe with enabled focus, and pure visible-slice bounds cover both overflow
  sides and offscreen cards.
  Home shell tests check that the signed-in identity clears both the compact
  rail and top crop during loading and an RTL large-text error.
  `TvContrastFixture` shares theme cases and measurement output between the
  hero and action suites. Hero tests render full-shell Home and item detail
  screens across embedded, production server and low-contrast custom themes,
  missing art and real bright and dark local reference photographs, verifying
  rendered glyph pixels against adjacent background pixels at 4.5:1 normal
  and 3:1 large thresholds, unchanged title and focused action bounds and
  focus, and preserved focal artwork, with 36 full-shell proof images and
  measurements written to
  `app-tv/build/outputs/tv-hero-contrast-previews`.
  Preview tests render original widescreen artwork at 1280x720 in LTR, LTR
  150%, RTL 150%, missing artwork, long-title, bright refresh loading,
  long-title refresh-error, RTL 150 bright error and RTL 150 progress-shelf
  states (including the lower peeking shelf) plus a compact 960x540 preview to
  `app-tv/build/outputs/tv-home-previews`, using local-only
  validation photos when present and falling back to the original generated
  fixtures. `MarinerTypographyTest` locks the TV `MarinerTvTypography` and
  `MarinerTvSpacing` compact/large-text/standard tiers, minimum action heights
  and semantic scale.
- TV person tests cover identity checks, credit paging and retry, filtering,
  late expiry, and independent state for a repeated title. The production shell
  opens cast and crew credits for the same person, follows their filmography
  back into the original movie, and uses hardware Back to check focus, exact
  credit bounds, D-pad navigation and scoped credentials. Remote tests cover
  a person moving offscreen and a missing credit on return.
- TV previews cover poster-only heroes and multi-column credits, with tests
  for repeated roles, missing season art, reversing one page to the last
  season and Search focus after returning to reordered results.
- TV detail tests cover item, show and season mapping of hero metadata, season
  overviews, localized season numbers preserved for custom-named seasons across
  show lists and season detail with and without year, without duplicate labels
  for localized default or blank names, including specials and missing-year
  fallbacks, and without repeating movie or show fallback metadata in lower
  Details rows; mapped visible-output regressions assert these labels on both
  screens. Episode artwork and missing state, cinematic full-shell previews to
  `app-tv/build/outputs/tv-detail-previews` (LTR, LTR 150%, RTL 150%, missing
  artwork, long title and compact 960x540 plus a 1920x1080 standard preview
  with original widescreen artwork, and custom-named season previews with and
  without year), and actual remote-mode D-pad journeys
  through the real TV shell for all three screens covering initial
  Play/first-season/first-episode focus, safe 5% crop geometry and ring pixels,
  reading paging, lazy off-screen season and episode traversal, lower metadata
  and credit page traversal with return to the last focused choice, load-more
  and episode open, Back and rail identity restoration across saveable
  recreation, RTL 150% mirrored rail directions, missing-art placeholder
  readability and focus, and the production fixture show/season/episode
  hardware-Back journey. Nested detail Back journeys assert focus before any
  further keys across offscreen episode-to-season and season-to-show returns,
  missing-art show and season returns, RTL 150%, and exact restored row bounds;
  remote-mode screen tests cover async Loading/episodes transitions, inserted
  offscreen seasons, and missing saved season/episode fallback without losing
  focus to the rail. Presentation assertions cover concise hero metadata
  and genres without repeated Details rows, unlabelled short synopsis with a
  full Overview section when it overflows, quiet Back and accent icon-led Play
  geometry. Item, show and season lower-layout regression tests assert Cast and Crew
  headings stay grouped with their first credit inside the safe frame or
  entirely below the fold at rest in LTR and RTL 150%, the short inline
  synopsis keeps no fake Overview heading, reading paging still reaches the
  lower credits, and the standard 1280x720 short-synopsis preview with local
  fixture photos keeps any clipped Cast heading off the fold. Bounded-artwork tests assert shared poster/backdrop paths request
  once, off-screen season and episode artwork stays unrequested until focused,
  and visible hero, row and credit artwork stays within the scoped loader; both
  TV store flavors run the remote-mode suite.
- TV rail shell tests cover the persistent four-destination start rail,
  compact browsing state and overlay scrim expansion without content reflow,
  a single focus ring on true focus with quietly filled selected tint and slim
  marker plus unboxed inactive icons, every localized label shown together
  with stable brand and icon column bounds, selected versus focused semantics
  and Port Light identity, single activation for remote Center, Enter,
  NumPadEnter and semantics click selecting each destination exactly once,
  ignored unpaired key-up after focus transfer, remote D-pad rail <-> content
  traversal in LTR and RTL, compact and expanded five percent overscan geometry
  for brand, selected marker, items, icons and labels in LTR and RTL without
  doubled safe insets or content reflow plus horizontal-only content inset
  preserving vertical scroll bounds, a full-height rail backdrop extending
  through the physical start edge with opaque label coverage and an outward
  feather beyond the expanded rail, Search query D-pad escape to the selected
  rail at an empty query or native layout cursor boundary with mirrored RTL,
  mixed Arabic/Latin bidi, trailing whitespace, collapsed selection and
  composing input rules, preserved cursor moves, modified selection keys
  staying in the field, Back dismissing the IME first while retaining query
  and reachable results, Arabic and French 150% label bounds inside rail item
  and overscan, reduced
  motion with expansion snapped, all labels visible, focus ring visible and
  focus scale disabled, hidden rail during immersive playback, retained
  per-destination stacks and scoped view models, reselect-to-root,
  Back-to-Home stack retention, legacy single-stack saved state migration,
  account-change clearing and Activity recreation. Production
  TV shell journey tests launch the real `MainActivity` over the fixture server
  for both store flavors and cover rail Home/Search/Library/Account navigation,
  cinematic Home hero details/back focus restoration,
  Center/Enter/NumPadEnter/semantics activation and unpaired key-up focus
  transfer, Home Refresh, retained search query and stacks, detail/back focus
  identity and saveable-state recreation without duplicate top navigation.
  `TvShellSeriesFixture` builds multi-season journeys from the shared server
  responses. The shelf geometry test enters with D-pad Down from Refresh
  before checking the painted focus ring and card bounds.
  Fixture gates hold and publish Home responses so production shell tests prove
  rail Search focus survives both a late Home load and background changed
  shelves while Home stays selected, without losing initial feed focus or Back
  identity. Delayed Refresh shell tests hold the real Home request and cover
  focus retention, Loading semantics, no repeat requests while busy, successful
  completion and failure notice retention. Focus state tests cover deliberate
  rail ownership, pending content restore after Home, show, season and item
  detail returns and Search Back fallback protection. Nested show/season detail
  production shell journeys cover offscreen episode/season restore bounds,
  missing-art show and season Back, and RTL 150% focus before any further keys. A shelved fixture regression exercises the real shell
  from a lower
  Continue watching card into the rail, back into content, and across a Search
  tab switch and hardware Back to restore the same card identity. Browse/Library
  grid tests cover horizontal moves to adjacent items
  before the shell consumes the toward-rail arrow, both directions in RTL and
  row-edge handoff to the rail.
- Both apps use `BackDispatcherFixture` from `core:testing` to send system
  Back through the real AndroidX dispatcher. The fixture pins the same
  Apache-2.0 NavigationEvent library already resolved by Navigation 3.
- TV previews and contrast metrics use `app-tv/build/outputs` for Play Store
  and `app-tv/build/outputs/amazon` for Amazon. This keeps simultaneous
  test tasks from truncating each other's evidence.
- TV visual suites share overscan, text layout, focus-ring pixel and contrast
  measurements in `TvVisualFixture`. `TvContrastFixture` renders the production
  shell and `TvMediaCardFixture` supplies matching shelf and grid state to
  geometry and preview tests. `TvHomeVisualFixture` shares the Home
  shell, remote input, shelf pivot and safe-crop checks across suites.
  `TvDetailFixture` shares the Detail host and focus checks. Home and Detail
  previews use `TvArtworkFixture` to select photos by scene so concurrent
  fetch order cannot change which artwork appears in a capture.
  `PlatformNodeFixture` captures Android
  accessibility bounds and actions independently of Compose test semantics.
  Mobile Browse queries the platform provider directly to check the full
  layout selector targets after scrolling under the header at 200% in RTL.
- `TvBrowseScreenTest` exercises Back after the selected library moves
  outside the original viewport and fallback when that library disappears.
- `TvSearchScreenTest` drives the remote across 20 titles and 12 people,
  checking lazy composition, activation and focus retention during paging.
- `TvPlaybackGeometryTest` checks focused transport and Close bounds against
  the overscan frame at normal and double-size RTL text, and writes captures
  under `app-tv/build/outputs/tv-playback-previews`.
- Collections and Favorites tests check scroll access to picker fields,
  membership and paging, bounded artwork, large RTL labels and distinct
  accessibility actions for opening and removing favorites.
- Smart playlist screen tests cover long names, tablet content widths,
  large-text editor actions and access to controls in compact layouts.
  Rule and editor tests share clause and provider fixtures while checking
  field operators, serialized rules and delayed preview responses.
- `TvPlaybackFixture` shares playback setup, readiness events and remote
  key actions between both stores. TV playback tests cover late playlist cleanup,
  account changes and engine release after failed preparation. Both TV
  flavors exercise surface replacement, cancellation during a new load,
  stopped Activity startup and an HTTP 401 behind a burst of 128 player
  transitions with a stalled collector.
- `NativePlaybackSettingsTest` covers independent audio and caption overrides,
  unsupported and stale choices, resolution caps, speed and paused position.
  Compose settings tests cover mobile selection and TV Back focus restoration.
- `TvPlaybackMarkersTest` covers direct and HLS seeks, progress, pending
  analysis, unavailable markers, expiry and late responses. `TvMarkerActionsTest`
  exercises D-pad navigation, Back, RTL, prompt expiry and chapter selection.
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
- Both shell theme suites run the same `ThemeContractFixture` scenarios through
  their own repository, session and localized message adapters. `core:testing`
  supplies the theme gateway fake and verifies the active design palette.
  Core cache tests suspend reads and writes across account changes
  to verify that an old snapshot cannot replace a newer theme.
  Same-account sign-in tests cover delayed expiry and queued theme work
  across session generations in the coordinator and both shells.
- M12 theme/artwork tests cover the 0.4.3 manifest (90 endpoints / 91 DTOs),
  theme boot script parsing/bounds/content-type/optional-auth expiry via
  auth/me, no wrong-account cache on anonymous boot, cached snapshot restore/
  sign-out clear/public signed-out uncached boot, background theme selection
  boot-stale foreground refresh, full Material3 role mapping with mariner-
  light/custom token equality and contrast, localized nine built-in theme
  names/descriptions with upload fallback, parsed layout/capability locks,
  scoped artwork fetch URL/redirect stripping/content-type/10 MiB cap/statuses,
  rendition boundaries, sampled pixel budgets, same-frame sign-out and
  return, delayed artwork delivery, all eight JPEG EXIF orientation
  transforms, malformed/truncated/unknown EXIF metadata fallback and bounded
  decode rejection/cap, bounded transient retry/backoff/Retry-After floor/
  exhaustion, atomic namespace configure/concurrent load slot accounting,
  RemoteImage retryRevision/lifecycle resume, mobile/TV artwork/avatar path
  mappers and season/cast/crew/party/account rendering, lazy TV Home
  composition semantics for composed cards without asserting network GET
  counts, lazy avatar picker composition and TV overlapping Back ordering,
  typed image endpoint path/status contract coverage, six-locale mobile/TV
  string parity and RTL/large-font/TV focus tests. Account theme catalog
  regression tests drive the real mobile and TV Account routes through the view
  model and repository with a bounded empty 200 catalog, failure, explicit
  retry/refresh, selection, recomposition/lifecycle re-entry and account scope
  switching with stale response fencing, asserting one catalog load per scope
  without a request loop.
- `LoginScreenTest` captures both sign-in steps on a 360dp phone using
  an example server and empty credentials. It checks focus and the visible
  enabled or disabled action on each step.
- Shared design component tests check indeterminate progress on loading
  buttons and separate lines for the track name and selected value at 200%
  text size. They also cover buttons, fields, messages, top bars,
  cards, list rows, metadata rows, progress semantics, 48dp targets, click and
  read-only states, RTL and large font behavior, the non-sensitive search
  field controlled selection with no password or autofill content type, and
  secure password masking plus autofill structure. Secure editing tests cover
  ordered edits and exactly one same-turn submit, delayed parent echoes,
  rapid retyping after a clear, cursor placement, composing text, external
  replacement and clearing. Rendered primary action tests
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

ADR-000 requires one SHA-256 pin for the Gradle distribution. The wrapper
verifies the ZIP on download; cached installations skip this check. See
`CONTRIBUTING.md` for the fresh-download test during upgrades.

Guards cover the Gradle toolchain and wrapper, module boundaries, networking
isolation and credential scope, encrypted session ownership, test presence and
enabled tests, design tokens (Kotlin and XML), generated localization parity,
RTL, Kotlin safety, package naming and file-size budgets, dependency allowlist
and pinned catalog, verification wiring, documentation/ADR hygiene,
server/account-scoped offline isolation, accessible typography/touch tokens,
release privacy and pinned CI, and the OpenAPI contract manifest.

ADR-001 follows literal `project` calls through module build scripts, including
named `path` arguments, quoted configurations and `add`. Core cannot reach an
app shell. TV cannot reach `:core:offline` through packaging dependencies;
test and compile-only edges do not package it. Run `bash scripts/adr/adr-001-test.sh`
for the guards gate's isolated mutations. This static check combines variants
and cannot resolve computed paths, plugin-added dependencies or Gradle
exclusions. The release gate checks both merged TV manifests separately.

## Verification gates

`bash scripts/verify.sh` runs applicable gates based on changed paths against
`HEAD` (including staged and untracked files). Each gate reports elapsed and
cumulative seconds, including the failing gate on an unsuccessful run.
App unit tests use one JVM per four available processors, at least one,
capped at three for mobile and two per TV variant. Gradle's worker limit
still applies across tasks. Use `./gradlew --max-workers=1 test` to diagnose
resource contention. Every gate is independently runnable:

| Gate | Command | Covers |
|---|---|---|
| `guards` | `bash scripts/verify/guards.sh` | ADR checks and static guards |
| `lint` | `bash scripts/verify/lint.sh` | ktlint and Android debug lint for the mobile shell, both TV flavors and all six Android core modules (`api`, `offline`, `design`, `playback`, `session`, `testing`) (warnings are errors) |
| `unit-test` | `bash scripts/verify/unit-test.sh` | `./gradlew test` across modules |
| `assemble-mobile` | `bash scripts/verify/assemble-mobile.sh` | `:app-mobile:assembleDebug` |
| `assemble-tv` | `bash scripts/verify/assemble-tv.sh` | both `app-tv` debug flavors |
| `release-build` | `bash scripts/verify/release-build.sh` | unsigned release builds for mobile and both TV flavors, plus merged TV permission and startup component checks |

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

`scripts/dev-test.sh` runs launcher cases concurrently in isolated sandboxes.
Each case cleans up its own fake processes and the gate waits for all results.
The tests exercise the launcher against a fake SDK, fake Gradle wrapper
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
