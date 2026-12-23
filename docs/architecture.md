# Mariner Android architecture

## Modules and layers

```
app-mobile (phone / tablet, Compose + Hilt)
app-tv (Android TV / Google TV / Fire TV, Compose + Compose for TV dependency + Hilt, store flavors)
        |
        v
core/
  api          Retrofit/OkHttp boundary, MarinerJson, MarinerError, ServerAddress,
               ServerScope, RetryPolicy, AuthInterceptor, AuthCredentialsProvider,
               MarinerEndpoint catalog
  session      Session, SessionPersistence, EncryptedSessionPersistence,
               AndroidKeystoreSessionCipher, SessionStore
  playback     PlaybackPlanner/PlaybackProbeSummary/PlaybackProgressPolicy/state machine,
               Media3/ExoPlayer boundary, secure OkHttp Media3 DataSource
  offline      OfflineDatabase (Room), OfflineDownloadEntity/DAO, OfflineStoragePaths,
               WorkManager sync boundary
  design       MarinerPalette, MarinerTheme, MarinerTypography, MarinerSpacing,
               MarinerRadius, Port Light assets, shared DestinationScopeStore
  testing      Shared test fixtures (MockWebServer shell server), test-only
               in-memory AndroidKeyStore JCA provider, rules and dispatchers
build-logic/   mariner.android.application and mariner.android.library convention plugins
localization/  catalog.json source for generated app string resources
scripts/       verification, dev launcher, ADR guards, contract manifest and localization generators
```

Decisions behind this layout are recorded in `.agents/decisions/` (read the
[ADR index](../.agents/decisions/README.md) first). Key rules:

- **ADR-000** -- Gradle wrapper, version catalog and build-logic convention
  plugins are pinned by the repository. AGP 9 built-in Kotlin is used.
- **ADR-001** -- one repository, shared `core:*` modules, separate mobile and TV
  app shells; Fire TV uses `app-tv` product flavors.
- **ADR-002** -- `core:api` is the only networking boundary; DTOs follow the
  server OpenAPI contract additively; credentials are origin-scoped.
- **ADR-003** -- `core:session` owns session state; secrets use encrypted
  persistence; passwords are never stored.
- **ADR-004** -- testing is mandatory with JUnit4-compatible Android tooling.
- **ADR-005** -- design tokens are the only source of colour; UI strings are
  localizable.
- **ADR-006** -- package by capability; no `utils`/`helpers`/`common`; Kotlin
  safety and no em dashes.
- **ADR-008** -- change-scoped verification through `scripts/verify.sh`.
- **ADR-010** -- offline storage and background sync are server/account-scoped,
  path-safe and isolated in `core:offline`.
- **ADR-011** -- accessibility, honest states and native phone/TV idioms.
- **ADR-012** -- shared semantic typography, spacing and 48dp touch tokens.
- **ADR-013** -- release privacy, unsigned release build gate and pinned CI.
- **ADR-014** -- OpenAPI contract manifest and DTO fixtures.
- **ADR-015** -- generated localization resources from one JSON catalog.
- Milestone 1 adds the verified auth/Home contract manifest, `SessionStore`
  lifecycle, encrypted DataStore persistence, Hilt DI, shared Compose
  components and the Login/read-only Home shells. Review hardening adds pinned
  Kotlin DTO checks, localized error mappings, secret redaction, fail-closed
  sign-out markers, stale-client credential fencing and accessible Home
  refresh/metadata/artwork semantics.
- Milestone 2 adds Discovery read path, and Milestone 3 adds Media3 playback
  planning, secure media transfer, direct/HLS sessions, progress sync, player
  UI and review hardening. The bearer-authenticated client targets server
  v0.4.0+; older cookie-only server tags are not supported, while additive DTO
  defaults tolerate missing HDR/HLS metadata fields.

## Server contract

The server owns the API and data contract. The client uses:

- `Authorization: Bearer <session-token>` for authenticated requests.
- `X-Mariner-Device` with the server-issued device token.
- `ServerAddress.normalize` before creating a Retrofit client, defaulting a
  scheme-less address to `http://`, preserving path prefixes and stripping
  query/fragment/trailing slashes. Embedded credentials and unsupported schemes
  are rejected; `isCleartextRemote` flags non-local plain HTTP for warning.
- `ServerScope` restricts credentials to the configured scheme, host,
  effective port and base mount path. Safe path validation rejects traversal
  and nested encoding; credentials are stripped on cross-origin or out-of-mount
  requests and redirects. Cookies and the HTTP response cache are disabled.
- `Accept-Language` is attached only inside the configured server scope from
  the current locale provider and stripped on out-of-scope/cross-origin
  redirects, so the server can localize metadata, genres and season/people
  names alongside the client UI.
- `RetryPolicy` defines the bounded retry policy for bodyless GET requests on
  transient failures, capped at eight attempts and 30 seconds; mutations are
  never retried. Request-execution wiring uses single attempts in Milestone 1
  and lands with the streaming/mutation transport work; the policy is unit
  tested.
- `MarinerError.from` maps HTTP, serialization and IO failures and preserves
  the server `ErrorBody` code additively; a `UnauthorizedContext` distinguishes
  credential rejection from session expiry. UI code maps statuses/codes to
  localized strings and never renders raw server prose as primary text.
- `MarinerClient`-style API clients use end-to-end tested typed methods:
  M1 `login`, `me`, `logout`, `home`; M2 Discovery read path `browse`,
  `item`, `show`, `season`, `seasonItems`, `search`; M3 playback
  `technicalInfo`, `playbackState` (404 -> null), `updatePlaybackState`
  (204 -> null), `startHlsSession`, `endHlsSession`, `hlsPlaylistStatus` and
  the HLS file-serving endpoint, plus `MediaRequestResolver` for scoped
  stream/HLS media URLs and `mediaHttpClient()` for Media3 transfer; M7
  discovery breadth adds favorites list/add/remove and browse-favorites,
  collections CRUD/items/add/remove with XOR membership probe
  (`contains_item_id` or `contains_show_id`, never both), smart playlists
  CRUD/items, genres list/detail/items and people list/detail/credits; M8
  account/onboarding adds profile update, password change, preferences
  get/set/reset, own devices list/rename/merge/revoke, own sessions list/
  revoke and own stats (12 endpoints / 13 DTOs); M9 adds the public locale boot
  script endpoint; M12 adds theme catalog/profile selection/boot script and
  four typed image-serving routes. The pinned manifest covers 90 endpoints and
  91 DTOs, including browse scope/request/filter, detail credits/genres/
  seasons, playback technical/HLS, M5 subtitle/marker/trickplay/next-up, M6
  party rooms/chat/control/events and room/viewer SSE, M7 organization/
  discovery responses, M8 account/onboarding responses, the locale boot
  payload, theme metadata and item/show/season/person image routes (200 bytes,
  302 redirect, 401/404). Path parameters are
  escaped as single segments by `MarinerPathSegment`, including HLS serving
  path segments. `MarinerEndpointCatalog` and the checked-in manifest at
  `core/api/src/test/resources/contracts/openapi-used.json` are verified by
  `ContractManifestTest` and the pinned Kotlin DTO parser; DTO models mirror
  the server OpenAPI document, and the hand-written boundary owns headers,
  retries, cancellation, streaming, downloads and error mapping. Playback DTOs
  use additive defaults for older-server missing HDR/HLS fields, `hdr` is
  omitted from HLS start queries unless HDR is requested, and M5-M8 pin
  subtitles, markers, trickplay, next-up, party/live-event, discovery and
  account/onboarding shapes with additive defaults, source-compatible
  constructor ordering for `Person`/`BrowseRequest`/`MediaItem`/`User` and
  `UserProfile`, bounded preview fetching, tolerant trickplay frame decoding,
  scoped subtitle/sprite/SSE transport, registry-typed preference JsonElement
  pass-through and typed error mapping for malformed or unknown responses.

## Design system and localization

`core:design` holds the `mariner-dark` palette tokens, Material 3 theme mapping,
XML colour and theme resources, `MarinerTypography`, `MarinerSpacing`
(including the 48dp minimum touch target), `MarinerRadius` and the Port Light
vector mark and app icon. Apps use `MarinerTheme`, `MarinerPalette` and shared
tokens; raw colour or typography literals belong only in `core:design`.
`MarinerContrast` owns composited WCAG checks, keeping valid server
`on-primary` pairs and choosing the strongest accessible semantic foreground
when an enabled primary action pair falls below 4.5:1. If every semantic
foreground fails, it falls back to trusted black/white extremes, and when no
foreground can pass over a translucent container on bright and dark video it
uses a safe opaque black/white action pair without rewriting resolved
theme tokens. The resolved pair is cached once per immutable
`MarinerThemeSnapshot` with an opaque-container fast path and is shared by
mobile and TV primary actions. Playback chrome gradients fade their dark
scrims to transparent beyond the control region while keeping content support
at or above the chrome minimum alpha and leaving idle playback transparent.

Localization resources for `en` (default), `ar`, `de`, `es`, `fr` and `pt`
are generated for both apps from `localization/catalog.json` by
`scripts/localization/generate.py`; generated XML files are not hand-edited.
Top-level `app_sections` scopes each catalogue section per app shell so TV only
receives consumed strings and generated resources need no unused-resource
suppression. Keys and format placeholders must match across all locales.
Feature strings land in the catalog as features ship; RTL is enabled in both
manifests.

Shared Compose primitives in `core:design` cover buttons, text fields with
IME/focus support, message/loading states, inline retry errors and M2
discovery chrome (`MarinerTopBar`, `MarinerSectionHeader`, `MarinerMediaCard`,
`MarinerListRow`, `MarinerMetadataRow`) with accessible semantics, 48dp targets
and RTL/large-font support. The mobile
shell uses Hilt `AppViewModel`, `LoginViewModel`, `HomeViewModel` and M2
discovery ViewModels with a `SessionGateway`/`DiscoveryGateway` seam,
immutable UI state and lifecycle-aware collection.
Login exposes server/username/password fields, remembered address, cleartext
warning, inline errors and typed session notices. Field prompts use the shared
muted theme token like the Apple sign-in hints. While the keyboard is visible,
the decorative Port Light horizon, brand, tagline and form heading collapse,
scrolling clips to safe drawing and IME bounds, the form tightens its vertical
spacing so username, password and Connect stay above the IME at compact sizes,
and large text scrolls naturally. The first-step heading does not repeat the
Mariner title. Server entry validates with the production `ServerAddress` rules
before advancing, typed failure targets from `LoginViewModel` route
address/connection errors back to a focused, editable server field while wrong
credentials stay on credentials. The remote cleartext warning derives from the
shared normalized effective HTTP address on both steps, including inferred
schemes, and displays that safe address without query, fragment or embedded
credentials; loopback and `.local` hosts remain exempt and guidance never
suggests a downgrade. Credentials summaries show only the normalized address
and never echo invalid input, while editable fields keep the address as
entered and login state diagnostics redact address, username and password. The
remembered address never overwrites an edit, and the password
stays in the view model and clears atomically only when the normalized server
changes. System Back returns from credentials to server without restoring a
stale step, and the next Back exits natively. Mobile Home renders a masthead with
direct Search, optional Account and More above loading, error,
empty and loaded states. Loaded content orders non-empty media sections as
Continue watching, Featured, Up next, Favorites and Recently added: the first
available media section leads (wide cards for Continue watching, poster cards
otherwise, or the first library row when Recently added leads), followed by a
Watch together spotlight or invitation when present and the Libraries rail,
then remaining sections/rows. More opens a modal bottom sheet with display
name, Offline/Downloads, optional Discover destinations and Actions with Watch
together and Refresh (disabled during loading or refresh); row actions dismiss
before navigating, and Close, Back or outside tap dismisses. Error state keeps
Try again, direct Downloads and any maintenance notice; loaded and empty states
surface maintenance, refresh progress and inline refresh errors, and empty
content distinguishes no libraries from empty libraries with refresh. Cards
keep metadata, progress, remote artwork (M12) with Port Light placeholders
(missing-art labels are not shown for existing art) and duplicate-safe keys for
lazy rows. Interactive controls respect 48dp targets, accessibility semantics,
large font scale and RTL.

M2 Discovery adds an auth-safe navigation shell with back-stack persistence
and saved-state-aware per-destination view-model owners managed by the shared
`DestinationScopeStore` (`DestinationScopes`) in `core:design`. Owners survive
configuration and Activity recreation, restore pending destination state after
a saved-state round trip, and clear both scope and saved state when a route is
popped or on sign-out/account switch, so production `hiltViewModel` lookups for
signed-in Home and destination routes receive the required saved-state creation
extras. Home exposes Libraries and
card/search destinations. Browse lists library entries with server
cursor/offset paging and dedupe; Item, Show and Season detail render verified
metadata, credits, genres and seasons/episodes; Season keeps loaded metadata
with independent episode errors/retry; Search supports query fencing, paged
results, people, suggestion retry and item destinations. Genre keys map to
localized labels with safe fallback; detail screens use Port Light placeholder
heroes and safe HTTP(S) trailer links. People detail, favorites, collections,
genres and smart playlists landed in M7; Browse/Favorites filter/sort controls
and People role/sort controls landed in M11; remote artwork transport landed
in M12.

M3 Playback adds pure Android Media3 rules in `core:playback`: direct-vs-HLS
planning from verified technical info/capabilities, progress-save throttling
and completion thresholds, playback phase state machine, and a Media3 boundary
that uses `PlaybackMediaRequest` scoped headers or a scoped OkHttp data source.
`core:api`'s `mediaHttpClient()` re-evaluates credentials/locale headers on
every request and redirect hop so Media3 playlists/segments never carry
bearer/device tokens cross-origin or outside the configured mount; static
header delivery is limited to local/tests. The app playback route opens from
Item detail with `PlaybackGateway`/`PlaybackEngine` seams, Media3 surface and
controls, direct/HLS planning, resume position, per-attempt
`client_session_id`, 60-second playlist-readiness polling with bounded 503
retry, far-forward and backward HLS reanchoring, direct `start_seconds` resume
anchor, progress sync with no fabricated duration when the HLS window duration
is unknown, explicit direct-to-HLS fallback once, replay-from-zero, immediate
401 session routing, safe error/status mapping, delivered-mode notice and
item-ID validation. Backgrounding a solo HLS playback stops its active reader,
keeps absolute position, duration and subtitle choice, and parks the player
paused; it final-saves progress when playback was Ready, while interrupted
startup (Loading) parks the resolved start position without a final save.
Foreground keeps that parked presentation, and explicit Play starts a fresh HLS
reader at the retained position (direct and local sources keep their source
across background pause). The fresh reader gets a new `client_session_id`; the
server may reuse a session ID. Reader cleanup is scoped to the attempt that
created it using its per-attempt `client_session_id` and account fence, so
delayed or superseded starts, stale DELETE requests, repeated stops and account
switches cannot end a replacement reader or act with another account's client.
Reader cleanup is bound to the exact start-generation client and only runs
while that client is still the active authenticated client, so a switch,
expiry, sign-out or same-user re-login skips cleanup instead of sending an
anonymous DELETE or borrowing replacement credentials. Failed or timed-out
cleanups and starts whose response never arrived stay in a bounded
unresolved-reader set. Before a later HLS start within one bounded
reconciliation budget, each unresolved entry is atomically claimed under a new
token before suspending. Claimed entries are excluded from overlapping
reconcilers even across Busy retries, claims are released on failure or
cancellation, and superseded attempts recheck the generation after awaits. A
known session retries its scoped DELETE first; failed or unknown entries fall
back to using the old client id only to detach the stranded server reader on
the new request shape, then the fresh playback reader attaches and the
temporary old reader is deleted, so single-slot replacement recovers without
reusing an ambiguous id. Temporary reader cleanup is owned independently of
its pending recovery record, so replacement or eviction cannot lose it. A 404
or 401 cleanup response resolves or drops the reader without retry, while
ambiguous timeouts, network failures and late responses are treated as
possibly still live and are never reused for a new playback reader. Unknown
or late starts are fenced by their original pending token, so cleared, evicted
or newer pending generations are never recreated or replaced; detached late
cleanups use a bounded retry without recreating stale ownership, and
superseded attempts abort after reconciliation and clean temporary readers
before starting any fresh reader. Reusable close keeps late-start cleanup
alive, while terminal ViewModel disposal bounds in-flight request lifetime and
releases recovery bookkeeping without cancelling pending final progress saves
or active-reader DELETEs.
Manual physical-device playback checks remain in `core/playback/README.md`;
release sign-off checks, including stale HLS DELETE, rapid pause/resume,
multiple-reader and account-change cases, are in `docs/release.md`.

## Offline storage

`core:offline` owns the Room database and download index (schema v3 with
non-destructive v1->v2->v3 migrations and exported schemas), keyed by
normalized server key, account ID and item ID. `OfflineStoragePaths` hashes
server/account partitions into directories, sanitizes identifiers and rejects
any path escaping its owning root. `OfflineFileStore` stages and commits files
atomically inside the account root; `OfflineDownloadRepository` enforces
account/server fencing, pending purge/delete markers, restoration/reconciliation,
local playback resume state, expiry/missing cleanup and failure retention;
`WorkManagerDownloadQueue`/`OfflineDownloadWorker` run unique account/item
download work through the app-installed `DownloadWorkRuntime` and
`DownloadFileTransport` seams with no tokens in work data. M4 uses a
single-local-copy-per-item invariant: a newer server rendition cannot delete a
committed ready local copy. Sign-out/expiry purge is local-only per ADR-010
(no server record deletion), scoped to the signed-out or expired account, and
durable pending markers prevent resurrection until local cleanup completes;
explicit download deletion remains the only remote-cleanup path.

The app mobile offline runtime (`OfflineModule`, `SessionOfflineDownloadsGateway`,
`ScopedDownloadFileTransport`, `OfflineSessionHooks`) streams download artifacts
through the core:api scoped Media3/download transport, mirrors server metadata,
polls active preparations for the Downloads UI, confirms session ownership
around commits, and verifies response user IDs. Downloads UI exposes list
states/progress/expiry/metadata, server-vs-local cancel/retry actions, pending
purge messaging and options selection (prepared copy tiers/codecs; original
direct save/share and subtitle/HDR burn-in controls are explicitly deferred for
a later milestone and are not shown as inert choices). Local offline playback
reads local resume state without network calls, persists progress/completion
locally, backs off server progress sync while offline, falls back online when a
copy is missing/expired/deleted, and releases access on sign-out/account
switch/purge.

M5 Player Extras adds subtitle selection/management, markers/chapters/skip
windows, trickplay scrubbing previews and next-up. Pure rules in
`core:playback` cover subtitle selection/VTT timing/overlay cues, marker
selection/skip windows, trickplay manifest/tile lookup, next-up eligibility and
side-loaded subtitle boundary capability. The mobile app renders selected
servable WebVTT through a custom Compose overlay driven by content position
(engine position plus HLS anchor/direct resume mapping, or parked absolute
content time when detached) with scoped bounded VTT
fetching, separate user-choice vs effective forced-track state, background
subtitle discovery without blocking playback, queued burn-in changes and
honest disabled controls outside Ready; burn-in-only PGS/DVD tracks restart
HLS with the verified `subtitle_track_id`. Subtitle management (search,
preview, download, delete) is reachable from playback/ItemDetail, refreshes
active playback through a scoped change signal and keeps 401 expiry fenced by
account/item/operation identity. Playback lifecycle ownership survives
management navigation; backgrounding pauses and detaches solo HLS for explicit
Play recovery, final-saving progress only from Ready.
Trickplay polls manifest/sprite self-heal with bounded attempts, validates
content type/bytes/dimensions and crops cached tiles without blocking
playback; markers poll with background pause/resume; next-up enforces
`missing_since`, timeout/retry/fencing, carries available artwork/runtime/
episode context and navigates without auto-play in M5 (preference-driven
autoplay-next landed in M9; remote artwork transport landed in M12).
Admin-only marker PUT remains deferred.
M5 review hardening also bounds preview/error-body reads, decodes trickplay
frames tolerantly, removes the 1.5s subtitle discovery cancellation, validates
preview/sprite content types and maps subtitle/next-up/trickplay errors
locally.

M6 Watch Parties and Live Events adds `core/api` party list/create/detail/join/
leave/ready/start/chat/control endpoints, room events and viewer invalidation
SSE transports, `core/playback` pure party/session/chat/control/timebase sync
and viewer-event routing/reconnect policies, and an app-mobile `party` feature
package plus signed-in `realtime` shell coordinator. `core/api` owns the single
authoritative SSE frame parser and HTTP attempt: strict UTF-8, bounded line/
frame/retry guards, atomic discard of malformed/oversized frames, persisted
Last-Event-ID sent on reconnect, 45-second read timeout above the server's
15-second keepalive, and typed Retry-After propagation as a reconnect floor.
Production uses one attempt per flow with app-owned reconnect loops (viewer
supervisor and party room policy) so no double loop runs; viewer events route
through a coalesced trailing invalidation bus to Home, Downloads and party
discovery while visible, refresh on reconnect, and stop on background/sign-out/
account switch. Party discovery has a session-fenced shared store with visible
5s/30s polling, Home Watch together entry/active-room spotlight and ItemDetail
Start/Join party actions for eligible items only. The lobby renders seat/presence
and ready gate rules (two present seats, all ready), confirms Live joins, fences
stale REST snapshots against newer SSE revisions and handles ended/gone/access
loss. The live player attaches to the server-owned shared HLS session through
the scoped Media3 boundary without ever deleting it, remaps transport through
PartyTimebase, recovers from a 404 session re-mint by resyncing/re-attaching,
handles natural item end, applies authoritative play/pause/seek controls and
seek holds, discovers verified shared burn-in subtitles with a pending/expiry
tracker, and runs paced chat/reaction outboxes with bounded history, toasts,
reduced-motion flyovers and terminal-state guards. Backgrounding pauses local
playback, stops room SSE/chat/subtitle work and keeps membership; foreground
re-fetches/resyncs. Closing/leaving executes POST /leave through an
application-scoped dispatcher so navigation/store clearing cannot cancel it.
Mapper/decoding failures stay in typed MarinerError.Decoding, 409 conflicts use
a generic localized party conflict message, and all strings are in six locales.
Activity shell and TV party surfaces remain deferred; Home start invitations
landed in M11, Devices and Sessions management landed in M8 Account and remote
artwork/avatar transport landed in M12.

M7 Discovery Breadth adds Favorites, Collections, Smart Playlists, Genres and
People. `core:api` exposes the 24 M7 endpoints with verified DTOs/fixtures and
source-compatible positional constructors; `SessionDiscoveryBreadthGateway`
wraps them with account fencing, typed `MarinerError` mapping and a shared
`DiscoveryBreadthGateway` seam. The collections membership probe enforces XOR
between `contains_item_id` and `contains_show_id` before any request. Mobile
feature packages are `favorites` (paged list, per-item unfavorite, ItemDetail
favorite toggle), `collections` (overview with create/rename/delete, detail
with paged structured entries/removal/delete/rename, shared AddToCollection
picker for items and shows with membership probes and create-and-add), `genres`
(localized list/detail with paged entries), `people` (paged list, resilient
person detail with independent credits and route-name fallback) and
`smartplaylists` (pure rule tree/draft/compiler/summary, list/detail/editor with
recursive AND/OR groups, lookup resolution, debounced live match preview and
change signal). Navigation/Home/Search/ItemDetail/ShowDetail integrate all
surfaces; Home exposes wrapping entries and Search people open Person detail.
Genre labels localize all 32 server canonical keys across six locales; open-tail
genres use the provider `name` (never the key or hashed `open_*` key), preserve
mixed-case/acronyms and title-case only lowercase with Web TV acronym handling.
Smart playlist editing mirrors verified server fields/operators/value types,
max depth eight, provider-to-metric mapping (`tmdb`/`user_rating`,
`tvdb`/`popularity` plus appended legacy metrics), sort tokens and Apple/Web
empty-sort defaults; unresolved summary lookups use a neutral localized
placeholder instead of raw IDs. Detail routes refresh on re-entry, removal
adjusts pagination offsets, refresh failures clear load-more state, editor
controls are disabled and fenced during save, stale lookup 401s stay
account/generation fenced, and menus/toggles expose current-value and selected/
radio semantics. Explicit M7 deferred parity: favorites filter/sort UI and
People role/sort controls landed in M11; People grid views remain not exposed;
remote artwork/headshots and the person images endpoint landed in M12; smart
playlists keep honest default ordering with no fake filters.

M8 Account and Onboarding adds profile editing, password change, watch stats,
own devices and sessions management, preference reads/writes for onboarding,
and the first-run/manual five-step Welcome Tour. Display-name precedence is
trimmed `profile.display_name`, then `user.display_name`, then username across
login, `auth/me` restore, `me()` and profile update so profile renames survive
relaunch. `core:session` adds additive profile fields with backward-compatible
serialized defaults and an atomic `SessionProfileFence` (server, user, profile)
for profile application; retained session notices are surfaced as a
dismissible signed-in banner and cleared after successful persistence or
sign-out. The Account screen owns independent profile, edit-profile,
change-password, stats, devices, sessions and Help sections with per-operation
concurrent mutation fences, current-session revoke protection, password-change
reload of devices/sessions, rename/merge session refresh, 30-second ticking
localized relative activity labels, sub-hour duration formatting, locale-fresh
formatting, and IME Next/Done plus client 8-character password validation.
While the user is scrolled to the end, late stats/device/session growth keeps
the bottom anchored so Sign out does not move under a tap; first load,
mid-scroll positions, viewport-only changes and restored scroll positions remain
untouched.
Change-password 401 ambiguity is resolved by probing `GET /api/v1/auth/me`:
valid session yields a wrong-password form error, invalid session routes
expiry, and probe failures stay typed without false sign-out. Mobile sign-out
lives only on Account under This device; Home no longer exposes a sign-out
control. The destructive action opens a confirmation stating that downloaded
media on this device is removed while the server library and downloads are not
deleted; the local purge removes only the signed-out account's downloaded
copies on this device, not other accounts' copies. Cancel, Back and outside
taps dismiss without signing out. Confirmation state is scoped to the current
signed-in session generation and clears when that session changes or is lost.
Repeated confirm taps and active `AppViewModel.signOut` submissions are guarded
per session so only the first takes effect. Sign-out is local-first: local
session clear precedes best-effort server logout, playback release and
local-only offline purge require the confirmed session generation, and failed
or pending local cleanup surfaces the signed-out maintenance notice. The
Welcome Tour is a modal full-screen Dialog owning Back and blocking underlying
interaction while saving; first-run completion/Skip writes the server
preference `onboarding.tour_completed` only after confirmation with retry, load
failure does not block Home, manual replay closes
locally without writing, and state resets on sign-out/account switch. Explicit
M8 deferred scope: a full Preferences settings UI and theme
selector/runtime/avatar picker/remote avatar-image transport landed in M9/M12.

M9 Preferences and Preference-Driven Playback adds a registry-driven
Preferences screen reachable from Account and persisted navigation. An
app-wide, account/session-fenced `PreferencesRepository` loads
GET /api/v1/me/preferences, exposes typed `PlaybackPreferences`, applies
optimistic writes with one trailing coalesced update per key, rolls back on
failure with per-row errors, validates applied responses, serializes
reset/submit with token-fenced cleanup, and keeps safe defaults on load
failure without blocking app or playback. The screen renders visible sections
in server order (never hidden/onboarding rows): bool switches, percent/int
sliders from server bounds, language pickers, oneof pickers, localized
labels/hints/options, source labels, reset actions (Match my device resets
`interface.language` via DELETE), disabled wait slider when optimistic autoplay
is off, selected/radio semantics and accessible unknown-key fallback. Confirmed
`home.ordering` and `interface.language` changes signal Home invalidation;
Home records missed hints while hidden/background/loading/error and drains once
when visible/loaded without hidden-screen requests.

Interface language runtime persists a non-secret local override for cold
launch, syncs profile preferences on sign-in/restore, resets to device on
sign-out/account switch, updates Locale/config/RTL/Accept-Language and
recreates the Activity without loops. Resolution matches Apple/Web:
profile language -> device/Accept-Language -> server default from
GET /api/v1/locale/boot.js (bounded/validated parsing of
`window.__MARINER_LOCALE__`) -> English, with safe fallback on boot failure.
Server theme boot/runtime was added in M12.

Preference-driven playback adds pure rules for effective playback preferences
and resume decisions. Next-up cards show a non-live countdown with static
polite heading, auto-advance at zero when autoplay is on (immediate for wait
0), cancel/fence on background, dismissal, replay, close, item/account change
or preference off; replay resets cached/gate state so next-up re-offers.
Finish routing applies stay/home/details only after next-up resolves without an
offer, is one-shot, lifecycle-gated to STARTED, and never navigates on auth or
failure. Resume behaviour supports ask (prompt above 30s and away from end),
resume, and restart for online and offline playback; pending prompts stay
paused across background and resolve on foreground/preference change; retry
after seek/reanchor/runtime failure uses current absolute/saved position.
Default volume applies to standard and party engines actively with clamping.
Subtitle auto-selection matches Apple/Web inputs (mode, preferred language,
prefer forced, probed audio language; no production device-locale fallback),
canonicalizes ISO 639-1/639-2 codes for foreign-audio/track matching, and
preserves manual Off/track and forced-rendering behavior. Theme selector/
runtime/theme boot, avatar picker and remote artwork/avatar/image transport
landed in M12.

M10 Android TV Shell adds the `app-tv` foundation over the shared core modules
(Compose for TV dependency, Hilt `TvModule`, `MarinerTvApplication` and
`MainActivity`; Play Store/Amazon flavors and baseline leanback manifest
posture remain). Encrypted session persistence/restore, remembered server
address, sign-out and typed session/storage notices match mobile, with a
dismissible signed-in notice banner above every signed-in TV route rather than
Account-only. Activity-scoped `TvNavigationViewModel` retains the back stack
with shared saved-state-aware per-destination owners (`DestinationScopeStore`)
and SaveableStateHolder; TV surfaces
cover Login, Home shelves (Featured/Continue Watching/Up Next/Favorites/
Recently Added and libraries empty-state distinction), Libraries/Browse with
paging, Item/Show/Season detail (missing-item play disabled), paged Search
with read-only people, Account/sign-out confirmation, and direct/HLS playback.
TV Home uses lazy vertical shelves and lazy horizontal rows with stable keyed
shelf/card identity (disambiguating duplicate keys without renaming real ids);
lazy composition keeps poster requests bounded to composed cards as shelves
enter view.
Focus is restored by shelf/card identity across content reorder, Back and
Activity recreation, falling back to the first card of the same shelf, then
the same card in another shelf, then the first card. Focus ownership preserves
top navigation/refresh focus through background updates, invalidates pending
targets removed mid-navigation, handles queued rapid D-pad moves into
uncomposed shelves, and keeps vertical scroll stable on horizontal same-shelf
moves (including RTL and clipped large text). TV tokens use custom
token-styled focusable surfaces and remote D-pad/center/Back handling with
explicit initial/fallback focus per screen/state, Account Back cancelling
sign-out confirmation and Browse/Show/Season focus restoration; Compose for TV
dependency is retained for platform compatibility. TV sign-in reserves the
IME-safe viewport for the focused field, validation warning or error and
Connect with token margins; when the keyboard leaves too little room, the
measured server summary yields to that priority content and returns when the
keyboard closes or space allows. Keyboard-open overflow keeps the focused field
fully visible with token margins, scrolling down only as far as the focused
field allows so the error and primary action stay visible when possible, while
other actions stay reachable by scrolling. TV playback
uses Media3 ExoPlayer and core:playback rules/boundary with scoped
`core:api` MediaRequestResolver transport: direct/HLS planning, saved
resume/completed handling, unique client session id, bounded HLS start 503
retries and playlist-readiness polling/timeout, HLS response validation and
cleanup, one-time direct-to-HLS fallback with a notice only while fallback is
Loading/Ready/Buffering, reanchor duration preservation, throttled/final/
completion progress writes only from Ready with a valid active player, and
Android Application lifecycle policy that parks active Loading/Ready playback,
ends HLS best-effort, resumes active playback at the preserved anchor, restores
paused playback without autoplay, and preserves Failed/Ended screens unchanged.
Config/Activity recreation does not close playback (`isChangingConfigurations`
guarded, close only on explicit Back/Close, dispose on ViewModel clear).
Malformed or unsafe server IDs/body responses map to typed localized errors
rather than crashing; detail identity is validated before navigation/playback.
TV intentionally requests no HDR by default (empty HDR/high-bit-depth
capability sets); `delivered_mode` is ignored with no tone-map notice. Deferred
TV scope in M10: subtitles/burn-in, markers/chapters, trickplay,
next-up/autoplay/finish, resume ask/restart/preferences/volume, account
management beyond sign-out, offline downloads, favorites/collections/genres/
people/smart playlists, parties, music/album UX and runtime interface-language
boot (remote artwork landed in M12).

TV playback controls use `TvPlaybackControlsHolder` with an injected monotonic
clock and explicit activity, eligibility, fallback and accessibility
transitions. Steady Ready playing hides the overlay after the idle timeout
(3 seconds by default, 6 seconds while the direct-to-HLS fallback notice is
active), progress updates do not reset the deadline, and interaction or reveal
restarts it. Hidden controls move focus to the root; D-pad directions, Center
and Enter reveal controls without activating them, while media play/pause,
play, pause, rewind and fast-forward keys remain active and reveal controls,
ignoring held repeats. Back exits from either state, while the onscreen Close
button is rendered only when controls are visible. Controls stay visible while
paused, buffering, loading, ended, failed or scrubbing. Touch exploration
reveals hidden controls and keeps them visible indefinitely regardless of
timeout; otherwise the system recommended timeout extends the idle interval
(including an infinite timeout). Fallback entry reveals a longer readable
notice interval, and revealed controls keep play/pause, seek (with a
position/duration slider description) and exit reachable by remote and
accessibility actions.

M11 Mobile Discovery Polish adds shared discovery query state and UI over the
verified server filter/sort contract: Browse, Favorites and Person credits use
the shared recursive filter sheet, ordered sort draft and grid/list toggle;
active filters render removable chips with localized summaries; Person credits
use POST /api/v1/browse with person scope; 422 invalid-query responses remain
recoverable with visible query controls and a reset action that restores the
filter-free default-sort request; filter lookups are account/generation fenced
before state updates or 401 expiry and surface lookup errors with retry;
discovery text and provider/metric values are trimmed at compile/validation/
apply time while smart-playlist stored rules stay unchanged; opaque unknown
filter nodes are rejected with a localized unsupported message; query bars/
chips and People controls scroll with listings and the layout toggle wraps;
People exposes role/sort/direction controls with verified omission semantics;
person credits omit the end-of-list footer when empty; Favorites removal
cancels/invalidates in-flight load-more with a separate paging token so stale
pages cannot overwrite totals/offsets; Home watch party invitations require
known progress for continue-watching, keep server-gated missing_since/album_id
eligibility and continue/up-next/featured priority, use only the primary
Featured card, clear errors/busy state on reload or invite changes, and expose
busy/error accessibility state. Explicit M11 deferred parity: People grid view
is not exposed; discovery filters expose the shared smart-playlist operator
subset (server-valid wider operators such as rating >, year <,
original_language in and kind eq are not offered); Home invite cannot exclude
music-library items without an item library id field and Featured spotlight
does not rotate by UTC day; remote artwork/headshots and the person images
endpoint landed in M12.

M12 Theme Runtime and Remote Artwork adds server themes and bounded artwork/
avatar transport across mobile and TV. `core:api` adds GET /api/v1/themes,
PUT /api/v1/me/theme and public GET /api/v1/theme/boot.js with bounded,
validated `window.__MARINER_THEME__` parsing, engine flag/capabilities/layout
and theme summaries, plus scoped `fetchArtwork` with relative/absolute URL
scope validation, cross-origin redirect header stripping, image content-type
validation, a 10 MiB streaming cap and typed outcomes. The boot endpoint uses
OptionalAuthUser, so an expired bearer yields an anonymous 200; Android
validates an authenticated session through GET /api/v1/auth/me before
authenticated boot, routes expiry there, and never caches anonymous boot under
an account key (boot 401 remains defensive only). A non-secret, account-scoped
DataStore theme cache restores the last valid snapshot before network and
clears on sign-out/account switch; signed-out remembered-server public boot is
uncached. `core:design` owns token parsing/alias-cycle resolution, embedded
dark/light baselines, state-backed `MarinerThemeRuntime` driving all existing
`MarinerPalette` call sites to recompose without per-screen changes and a
complete Material3 ColorScheme mapping (surface/onBackground/surfaceTint,
inverse roles, containers and fixed/fixedDim/onFixed/onFixedVariant roles)
with fallbacks/contrast tests. Account Appearance on mobile and TV loads the
catalog only after boot settles and engineEnabled, selects Server default or a
profile theme via setTheme with session profile fencing, localizes nine
built-in theme names/descriptions in six locales while uploaded/unknown keep
server text, and refreshes boot on foreground after a cancelled post-PUT
refresh. `showRatingText` capability is honored in mobile/TV detail metadata.
Remote artwork uses the shared bounded loader (4 concurrent, 64 MiB LRU, 64 MP
decode cap, 10 MiB source cap, Card 800/Backdrop 1920/Avatar 256 renditions,
power-of-two sampling plus exact cap/aspect downscale, JPEG EXIF orientation
transform, bounded transient retry with Retry-After floor, foreground/retry
revision retry, atomic namespace/fetcher updates and sign-out clearing) with
Port Light/initials placeholders across Home, Browse, detail heroes, cast/crew
headshots, season rows, Search, Favorites, Collections detail entries, Genres,
People/Person detail, Smart Playlist detail entries, party/chat, Account and
playback next-up on mobile and Home/Browse/detail/Search/Account on TV; lazy
TV Home composition bounds poster requests to composed cards as shelves enter
view. Avatar
pickers use lazy grids/lists with the verified shipped avatar catalog, Clear
option, profile updates/errors/401 fencing, and TV Back orders avatar picker
before sign-out confirmation. Four typed image-serving routes are pinned in
the catalog/manifest (90 endpoints / 91 DTOs); static `/avatars/{key}.webp`
assets stay outside the API catalog. Explicit M12 deferred gaps: layout roles
are parsed/exposed but not applied on Android; Collections overview and
SmartPlaylist list rows have no poster paths; offline Downloads rows have no
poster metadata; People grid remains unexposed; existing M11/TV deferred items
remain. `core:design` depends on `core:api` only for theme wire models (allowed
core-to-core per ADR-001, noted for future neutralization); mobile/TV theme
repository/loader/built-in copy duplication remains maintainability debt for a
future shared theme module.

`core:session` owns the signed-in lifecycle. `SessionStore` keeps one
`ActiveSession` owner snapshot containing the session metadata, authenticated
client and generation identity; the `session` StateFlow, credentials,
`authenticatedClient()`, `themeBootClient()` and per-client credential lookup
all derive from that snapshot. Publication is atomic: immediate `session`
collectors observe a session together with its client and credentials,
same-owner `auth/me` and profile refreshes stay visible, while account changes
stay fenced so clients from an earlier owner return no credentials. Sign-out
and expiry clear the retained client before publishing signed-out state. A
cancelled restore during `auth/me` validation retains the cached session that
was already published, and a cancelled sign-in before persistence completes
keeps the previous account. `SessionStore.signIn`
validates the address and credentials through `MarinerApiClient.login`,
persists the session using Android Keystore AES-GCM ciphertext in DataStore,
remembers the last successful server address as non-secret DataStore state,
and exposes the authenticated client for Home. `restore()` loads the cached
session optimistically, validates once with `GET /api/v1/auth/me`, clears on a
401 with a typed `SessionNotice.SessionExpired`, and keeps the cached session
usable when the server is unreachable. `EncryptedSessionPersistence`
serializes the session and runs cipher and key work through `SessionCipher` on
an injected worker dispatcher (`Dispatchers.IO` by default), so the production
Android Keystore lookup/creation and AES-GCM encrypt/decrypt stay off the main
thread while DataStore edits stay ordered. A failed cipher on write propagates
without replacing the stored session. Cancellation during worker encryption or
decryption leaves the stored record unchanged, while a write committed before
caller cancellation is kept. The encrypted-session pending-clear marker is
rechecked inside its atomic DataStore edit, and corrupt-record cleanup removes
the ciphertext only when it still equals the snapshot that failed to decode, so
delayed corrupt decodes or stale pending-clear reads preserve a replacement
written meanwhile. Persistence clear writes the pending-clear marker and removes
the ciphertext and marker inside non-cancellable work, then rethrows caller
cancellation after that work completes. Legacy stored sessions decode with
additive identity defaults. Malformed, truncated or tampered ciphertext and
undecodable payloads return null and clear the matching corrupt record without a
restore notice. A temporary cipher or Keystore access failure is typed as
unavailable and propagates: `SessionStore.restore()` publishes no active session
or credentials, preserves the stored record and sets `SessionRestoreFailed`,
and a later retry restores the session when cipher and key access succeeds.
Typed notices distinguish `SessionExpired`, `SessionNotSaved`,
`SessionRestoreFailed` and `SignOutClearFailed`. `signOut()` is local-first: it
clears local state before a best-effort server logout and writes a non-secret
pending-clear marker in session DataStore so a failed session clear cannot
resurrect the old account offline; a separate durable offline purge marker in
Room tracks local download cleanup for the signed-out account. Mobile Account
sign-out confirmation binds its operation to a non-secret `SessionSignOutFence`
(server, user and session generation), and `acceptSignOut(fence)` verifies it
under the mutation lock before acceptance, so stale prompts and same-user
re-login actions are skipped. Cancellation before acceptance, including while
waiting for locks, leaves the session retryable; once accepted, local
persistence clear and the coordinator's scoped playback release, offline purge
and restore-null hooks run to completion, while best-effort remote logout stays
outside locks and cancellable and caller cancellation still propagates after
accepted local cleanup. `SessionLifecycleCoordinator` requires the confirmed
session generation before releasing local playback or purging offline data and
scopes duplicate protection per session generation. `handleUnauthorized()` owns
contextual expiry, and async callbacks are fenced by a monotonic generation so
late work cannot resurrect a signed-out session. `SessionModule` in `app-mobile`
and `TvModule` in `app-tv` provide the production persistence, preferences,
store and gateway singletons for their respective app shells. Production-graph
JVM/Robolectric shell tests run those production graphs with encrypted session
persistence and an in-memory test Keystore; they do not install an APK.

## Placeholder identifiers

Application IDs and namespaces use the placeholder domain
`https://mariner.blue`:

- mobile: `blue.mariner.mariner`
- TV: `blue.mariner.mariner.tv`

## Localization, privacy and release

`localization/catalog.json` is generated into both apps' `values*/strings.xml`.
Both manifests explicitly allow self-hosted cleartext HTTP
(`usesCleartextTraffic="true"`), disable automatic backup/device-transfer data
extraction, and carry RTL support. No tracking SDK or analytics dependency is
present. See [release.md](release.md) for signing, store, privacy and device
sign-off procedures.
