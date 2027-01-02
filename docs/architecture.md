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
               WorkManager sync boundary (mobile only)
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
- **ADR-013** -- release privacy, unsigned builds and explicit publication.
  The application convention plugin reads both Android version fields from
  `gradle.properties` for the phone, tablet and TV packages.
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
  four typed image-serving routes. Personal downloads and sessions accept
  legacy arrays or v0.6 pages. The API validates each window, account and row
  identity before returning a complete list. Failed continuations never reach
  offline reconciliation. If a prepared copy appears to be missing, mobile
  requires a second complete read with matching identities before cleanup.
  Offset paging cannot guarantee an atomic snapshot across the two reads.
  The pinned OpenAPI 0.6.0 manifest covers 100 endpoints and
  104 DTOs, including browse scope/request/filter, detail credits/genres/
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
  `UserProfile`, streamed subtitle previews (Retrofit `@Streaming` so the
  preview reader checks size before buffering), tolerant trickplay frame decoding,
  scoped subtitle/sprite/SSE transport, registry-typed preference JsonElement
  pass-through and typed error mapping for malformed or unknown responses.

## Design system and localization

`core:design` holds the `mariner-dark` palette tokens, Material 3 theme mapping,
XML colour and theme resources, `MarinerTypography`, `MarinerSpacing`
(including the 48dp minimum touch target), `MarinerRadius`, `MarinerPalette`
(including the shared `OverlayScrim` artwork scrim token) and the Port Light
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
mobile and TV primary actions. Port Light brand actions expose the resolved
`PortLightActionContainer` and `PortLightActionContent` pair: the resolved
brand accent is preserved (flattening only when a translucent accent cannot
clear every semantic surface backdrop), the app canvas token is the preferred
foreground, then semantic foreground tokens and trusted black/white extremes
guarantee at least 4.5:1 text and 3:1 icon contrast; the pair is cached per
immutable snapshot. Accent foreground text, icons, loading indicators and
selected controls share cached `PortLightForeground`, resolved once per
snapshot against every semantic surface so lists and cards never run per-item
contrast scans. `accessibleContentFor` resolves readable content over other
semantic surfaces such as secondary capsules and disabled or loading states.
Playback chrome gradients fade their dark scrims to transparent beyond
the control region while keeping content support at or above the chrome
minimum alpha and leaving idle playback transparent.
On mobile, a solo player has one item-scoped owner across tabs. Minimizing
removes the full-screen route while retaining its owner, so the shell can
reattach the video surface above the tabs or beside the rail. Expanding pushes
the route over the current browsing stack. Activity recreation retains the
mini-player; cold restoration restores browsing only. Closing, replacing,
entering a party or changing sessions retires the owner. While minimized,
next-up offers are manual and finish preferences cannot redirect browsing.

System picture-in-picture requires an explicit request from a playing solo
video on a supported device. Android keeps the same activity and playback
owner while pinned. The single-task activity handles screen size and
orientation changes in place. Expansion resumes the same route; dismissal
or removal of the owner closes the pinned window. Normal backgrounding
still pauses playback.
Activity stop still pauses playback and parks HLS.

Mobile Browse captures playable `music` entries in response order before
deduplicating cards. `MusicQueue` in `core:playback` snapshots the loaded
tracks and addresses each occurrence by index. The music player replaces its
destination on a track change, retiring the old playback owner and fencing
late completions by destination identity. Music starts at zero and bypasses
episode offers and video finish preferences. The last track remains available
for replay. Queue state is in memory only; cold restoration returns to Browse.

Mobile solo playback keeps the seek track fixed while preview frames update in
the video area. The transport row groups playback and ten-second seeks at the
leading edge, with chapter actions at the trailing edge. The captions shortcut
and full settings share the same subtitle selection state and sheet. Both
hold the controls open through `PlaybackControlsVisibility`.
The screen passes a single callback set to the player. Transport commands
restart the idle deadline; the scrub controller owns seek commits and
preview cancellation. Root input observes touch holds before children
consume them, while only short taps on the video toggle the overlay.

Localization resources for `en` (default), `ar`, `de`, `es`, `fr` and `pt`
are generated for both apps from `localization/catalog.json` by
`scripts/localization/generate.py`; generated XML files are not hand-edited.
Top-level `app_sections` scopes each catalogue section per app shell so TV only
receives consumed strings and generated resources need no unused-resource
suppression. Keys and format placeholders must match across all locales.
Feature strings land in the catalog as features ship; RTL is enabled in both
manifests.

Paged discovery results on mobile and TV use `DistinctPages` in `core:design`.
It indexes first-seen card identities separately from wire offsets. Snapshots
retain their original length and order; continuing an older snapshot or a
list edited by a removal builds a separate index. No results live on the
shared key policy.

Shared Compose primitives in `core:design` cover buttons, text fields with
IME/focus support, message/loading states, inline retry errors and M2
discovery chrome (`MarinerTopBar`, `MarinerSectionHeader`, `MarinerMediaCard`,
`MarinerListRow`, `MarinerMetadataRow`) with accessible semantics, 48dp targets
and RTL/large-font support. Shared actions use a dedicated label style. Loading
replaces the leading icon with a spinner and exposes indeterminate progress
on the disabled button. Secondary actions use a tonal surface with an
outline reserved for destructive actions. Track and detail rows move the
trailing value below the title and subtitle when the available text width
is under 300dp or the font scale reaches 130%. The mobile
shell uses Hilt `AppViewModel`, `LoginViewModel`, `HomeViewModel` and M2
discovery ViewModels with a `SessionGateway`/`DiscoveryGateway` seam,
immutable UI state and lifecycle-aware collection.
Mobile sign-in, detail Play, Search submit and collection or smart playlist
creation use the contrast-checked Port Light action colors.
The credentials heading keeps a compact mark, and
the server summary identifies the target before the username field.
Remote HTTP uses a warning symbol alongside the localized warning.
The shared secure field reports user edits synchronously so a submit in the
same input turn sees the latest password. Its in-memory editor keeps selection
and IME composition when the form echoes an edit. The field recognizes up to
64 pending edits by weak reference without retaining password history. A user
deletion gets a distinct empty string so its delayed echo preserves newer input.
External replacements and clears update the editor. Mobile and TV check password presence at
submit time, including edits since the last rendered state.

On Android 17 or later, `LocalNetwork` checks permission and the active route
before password or TV code sign-in. It recognizes local names without mDNS
and resolves other hosts on an IO dispatcher, including split DNS. VPN and
cellular transports bypass the prompt. Address classification is a hint;
Android enforces access on the actual route. `LocalNetworkAccess` keeps the
pending action in memory until approval or dismissal. Session restore keeps
its optimistic offline behavior. A signed-in local server gets a nonmodal
access action on resume, without requesting permission in the background.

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
mobile and TV forms cancel `restoreForSignIn` on the first address edit.
Neither a late address nor a late read error replaces that edit. The mobile password
stays in the view model and clears atomically only when the normalized server
changes. System Back returns from credentials to server without restoring a
stale step, and the next Back exits natively. Mobile Home keeps the title
masthead with a visible Refresh action for loading, error, empty and loaded
states. Loaded Home selects one spotlight from the
existing `/home` response through `HomeSpotlightSelection`: the first playable
Continue watching card with progress, else the first playable Up next card,
else the first eligible Featured item (a show or playable item). The selected
card renders a full-width backdrop stage that bleeds behind the status bar
where the shell is edge-to-edge while the overlay masthead stays inside the
safe top inset, with a theme-aware top scrim at the hero and a persistent
theme-aware inset scrim while the feed scrolls that preserve system bar icon
polarity. A start-aligned column holds the title, metadata, overview when
not resuming, and Resume or Play plus Details. The title’s accessible name
includes the localized section. A short progress bar announces the watched
percentage and displays rounded-up remaining minutes alongside it, falling
back to the percentage when duration is unknown. The stage ambient tint is sampled from
the same bounded decoded artwork as the visible backdrop, sharing one fetch and
decode and clearing on artwork path or account namespace change, and feathers
smoothly into diffuse art-derived color while custom hero, card and refresh
progress lines mirror fill and travel in RTL. Continue Watching and Up next
rails use fixed 212dp 16:9 wide cards with adjacent content visible, metadata
including real rounded-up remaining time, and an independent 48dp Play or
Resume affordance only when the card is genuinely playable; section rhythm
follows the Apple 28dp spacing with 20dp phone gutters and 12dp rail title
gaps. Resume and Play reuse the existing
`DiscoveryDestination.Playback` route wired in `DiscoveryRoot`; Details reuses
the existing item or show route. The promoted card is removed from its source
rail so the same artwork is not requested twice, and a promoted Featured rail
is titled More to discover. Remaining content keeps the existing order:
Continue watching, Featured, Up next, Favorites and Recently added, with the
first remaining media rail or leading library row before a Watch together
spotlight or invitation and the Libraries rail, then remaining sections/rows.
Libraries render artwork-first cover cards using the first cover path from the
existing recently added row for that library, falling back to Port Light, with
no new server field or request. `HomeLayoutMetrics` measures the viewport to
choose the hero stage height (a deliberate compact landscape stage), screen
padding, poster card width, wide 212dp iOS rail card width, section spacing
and library cover width; wide tablets keep a bounded hero reading column
(720dp maximum) while shelves widen. The masthead, hero copy, party and
shelves share a leading edge. Account centers the heading and profile
within the same bounded column. When the
available height is compact, hero spacing, overlap and bottom padding tighten
and the stage height is fitted against the measured hero content height so
full 48dp Resume or Play and Details actions remain inside the first viewport
with status and navigation insets while keeping at least a four-row cinematic
backdrop; the measured height tracks font scaling and wrapped copy, so long
titles, RTL and large text still scroll naturally and stack actions at 150
percent text and above. A libraries-only feed and an empty media feed with an
active party or invitation keep their shelves or party card while surfacing
localized Home-specific highlights guidance (No highlights yet with a prompt
to browse libraries or the no-libraries message) instead of calling populated
libraries empty or claiming there is nothing to watch while a party is active;
the true no-row, no-library state keeps its no-libraries guidance. Error state
keeps Try again, direct Downloads and any maintenance notice; loaded and empty
states surface maintenance, refresh progress and inline refresh errors, and
empty content distinguishes no libraries from empty libraries with refresh.
Cards keep
metadata, progress, remote artwork (M12) with Port Light placeholders
(missing-art labels are not shown for existing art), duplicate-safe keys and
lazy row composition. Interactive controls respect 48dp targets, accessibility
semantics, large font scale and RTL.

The signed-in mobile shell hosts five persistent primary destinations: Home,
Search, Library, Downloads and Account. Compact widths use a floating inset
bottom bar. At 600dp and above, a persistent inset rail hosts the same
destinations. Both use a vertical tonal gradient, a fine border and a soft
shadow. Selected destinations have distinct glyphs and a radial accent
behind the icon. Selection changes snap when system motion is reduced.
Selected, unselected and selected-title foregrounds resolve through
contrast-safe semantic tokens across embedded, production server and custom
themes. Compact bottom bar items share the available width according to
their measured labels. If all five names cannot fit, icons retain their
semantic labels and long-press tooltips. The selected name appears inside
the bar below its icon, shifting inward at the edges to avoid clipping.
Touch targets remain at least 48dp. The rail
sizes itself from measured labels. The inset chrome keeps content and keyboard
insets single-sourced, so the last content item is never occluded. Each tab
owns a retained back stack plus tab-scoped saved-state-aware view-model and
saveable-state
scopes, so the same route opened in independent tabs keeps separate scroll,
UI and view-model state; only the session-scoped Home load is deliberately
shared. Switching tabs retains every
stack, reselecting the active destination pops it to its root and signals a
scroll-to-top, and Back pops the active stack then returns to Home from a
non-Home root. The selected destination, per-tab stacks and destination state
survive configuration and saved-state recreation, while sign-out and account
switches clear every tab stack and destination scope. Legacy single-stack saved
navigation state migrates into the owning tabs and persists the migrated stacks
immediately. Home and Library share one
session-scoped `HomeViewModel` load so cold start requests `/home` once.
A profile edit updates the displayed name without reloading. A new sign-in
resets the feed, outstanding party requests and queued refreshes, even for
the same account. Only the active destination owns foreground work, so inactive tabs
release Home visibility, Downloads polling and playback ownership while
retaining their state. The Library hub renders server libraries plus entries to
Favorites, Collections, Smart Playlists, Genres, People and Parties; Home
library taps switch to Library and open Browse. It presents an artwork-first,
lazily composed cover grid from the existing mapped Home library `coverPath`
values through the scoped bounded artwork loader with Backdrop renditions and
Port Light fallback for missing or failed art, without adding a server endpoint,
reloading `/home` or eagerly fetching every cover. `LibraryLayoutMetrics`
measures the viewport and font scale to choose one readable column on compact
phones, two on tablet portrait and three on wide tablet, scaling the minimum
column width up to 150 percent type so wide tablets keep multiple columns at
200 percent text while phones still use one, and caps the artwork minimum
height while letting cards grow with wrapped text. Each cover card places its
wrapping library name and localized type and count metadata over a
text-height-aware semantic `OverlayScrim` and `OnMedia` pair: the fade
finishes above the measured text block so every title and metadata line stays
at the token's protective alpha over arbitrary bright or dark artwork, with a
48dp floor and no repeated glyph on populated covers. Discover renders the six existing destinations as cohesive icon-led
tonal tiles with one visible label and the existing accessible action labels
and callbacks, keeping its heading semantics; the masthead page heading is the
single visible Library title rather than repeating a Libraries heading. The
masthead keeps Refresh (disabled while loading or refreshing), and refresh
progress and inline retry errors render in a dedicated slot between the
masthead and the grid so they stay visible at the top or while scrolled without
moving the retained grid content or scroll position and without covering
covers, while loading, error and empty states retain their actions and Discover
remains reachable. Reselecting Library scrolls the grid back to its first item, and
scroll, Back and tab state stay with the retained shell stack. The Home More
sheet and redundant masthead Search/Account/More controls are removed, primary
tab roots omit back arrows, and Playback, PartyLive and PartyLobby hide the
shell navigation.

Mobile Downloads renders the account-scoped offline library from the existing
mapped `DownloadItemUi` rows without changing storage, sync or network policy.
`DownloadsLayoutMetrics` measures the viewport and font scale to choose one
readable column on compact phones and accessibility text and two open columns
on wide tablets, with shorter chrome and a tighter row in compact landscape.
Rows are unboxed and compact: a small refined Portrait Port Light tile
anchors a bold title, a concise quality, size and meaningful-expiry summary,
one purposeful status indicator, essential failure and waiting information,
determinate or indeterminate slim progress with an accessible description and
concise percent label, and quiet icon-and-label actions (teal Play, tonal
cancel/retry and a localized Details toggle) with 48dp targets and no heavy
outlines or form-like full-width buttons. Primary Play uses the resolved
`PortLightActionContainer` and `PortLightActionContent` pair, while status,
progress, busy indicators, selected option controls, inline retry and top-bar
actions use cached `PortLightForeground` so production and low-contrast custom
themes keep text at 4.5:1 and indicators at 3:1. Delete is not repeated on every row:
expanding Details opens a polished panel with the complete localized metadata
list from `DownloadItemUi.metadata`, including subtitle track, HDR, delivered
dynamic range, size, progress, expiry, device and waiting playback, plus a
quiet destructive delete action that still routes through the explicit
confirmation dialog. The mapper keeps `metadata` complete, preserves every
previous fact in `rowDetails` (including HDR alongside delivered mode, subtitle
track and progress) and exposes the concise summary list. Server-versus-local
cancel and retry labels, busy and error live regions, inline refresh/action
errors and delete confirmation are preserved. Tiles use the bundled Port Light
mark and never touch the scoped artwork loader, so offline rows issue no
fetches and remain bounded by the lazy grid. A localized saved-on-device
summary heads the grid, and loading, empty, error and pending deletion states
use an unboxed Port Light horizon composition with a compact retry pill while
the top bar keeps Back and Refresh semantics.
Reselecting the Downloads tab scrolls to the top, and Back, tab retention,
account clearing and offline playback stay with the existing shell and
view-model behavior.

Mobile discovery shares `DiscoveryMediaRow` for poster rows, title fallback
and metadata formatting. Favorites uses one lazy grid with a single column
in list mode. `ListingFeedback` renders loading, recovery and paging controls;
feature state holders own request offsets, cursors and mutation policy.

M2 Discovery adds an auth-safe multi-tab navigation shell with a typed
`DestinationScopeStore` (`DestinationScopes`) in `core:design` for
saved-state-aware per-destination view-model owners across every retained tab
stack. Owners survive configuration and Activity recreation, restore pending
destination state after a saved-state round trip, and clear both scope and
saved state when a route is popped or on sign-out/account switch, so production
`hiltViewModel` lookups for signed-in Home and destination routes receive the
required saved-state creation extras. A replacement login resets all five
stacks and recreates the active Compose subtree even for the same user.
The saved reset counter keeps restored UI state aligned with its stack.
Popping or replacing a mobile route releases its owner immediately.
Both shells use `DestinationEntryKeys` in `core:design` to distinguish
a reopened screen from the previous one
even when both changes happen in one frame. Older saved stacks fall back
to the original scope key. Inactive tabs and the shared Home owner survive.
Tab switches reuse unchanged encoded stacks. Restoring another destination
defers creation of the shared feed until Home or Library opens.
Home exposes Libraries and card
destinations. Browse lists library entries with server
cursor/offset paging and dedupe, rendered as an adaptive lazy poster grid
through the scoped artwork loader with Port Light fallback and poster Card or
Backdrop-only renditions; Item, Show and Season detail render verified
metadata, credits, genres and seasons/episodes; Season keeps loaded metadata
with independent episode errors/retry; Mobile Search is a retained primary destination with a debounced typed field
(300ms), clear-query control, all/movies/TV shows/people scope controls and
scope-aware server `type` requests (`movie`, `tv` or unfiltered for all and
people) using the existing `/search` contract only. Typed search cancels
earlier debounce, in-flight search and stale paging responses through a
generation fence, ignores duplicate in-flight submits and keeps the submitted
query, scope, results and saved grid scroll across Back and tab switches
without persisting search history. The request lifecycle filters client-side
music from media results, keeps raw server paging offsets and hidden-page
paging honest, disables paging for people, maps typed failures to localized
retry and resets on session/account changes. All scope shows matching people
immediately even when the first media page is filtered out and still pages
media, while result counts report visible loaded media and people rather than
the media-only server total (paging shows a partial count label). Search keeps
editing focus, selection and keyboard for typing and blank submissions through
one stable control composition across compact threshold changes; a valid
explicit submit from the Search button or IME Search action cancels pending
debounce and dismisses the keyboard so loading and usable results appear
without another Back through the animated inset transition. Validation uses
the latest edit even before recomposition. If the automatic request for the
same query and scope has started, submission reuses it and ends editing.
With a blank query, Search offers Genres, People and Collections without
starting a request. Directory selections and person results stay on the
Search stack through Back and saved-state restoration. Library keeps its
own history.

Presentation
states cover discovery, loading, error/retry, results with restrained inline
suggestions, people-only with a people-scope action, tab-empty with a show-all
action, filtered-empty with load more, empty no-results and end-of-paging, with
settled counts and states announced through polite live regions. Results
render as a lazy adaptive artwork grid through the scoped artwork loader with
Port Light fallback, poster Card and Backdrop-only renditions, wrapped
kind/title/metadata copy, lazy Avatar headshots and distinct people rows; phone
portrait uses two columns, wide tablets use four columns, and accessibility
text uses one full-width horizontal card per result with bounded artwork. Large
text replaces scope chips with an accessible scope menu; normal widths pair
the native field with an intrinsic explicit submit and keep scope controls
below, while compact landscape hides the title and shares one row of field,
submit and scope controls above the IME and renders dense full-width result
rows without redundant media headings or full-width suggestion chrome so the
first result stays visible with suggestion. RTL mirrors controls and columns
without mirroring artwork, and saved scroll state is keyed by an opaque numeric
result identity rather than a raw query so a new search after clearing resets
to the top while Back and tab restoration keeps scroll. Full-shell preview
evidence for populated, people, discovery, empty, error, compact landscape with
insets and IME and with suggestion, tablet, long names, missing art and Arabic
RTL at 200 percent text renders to
`app-mobile/build/outputs/search-previews`. Mobile Library Browse uses
`BrowseLayoutMetrics`, `BrowseHeader`, `BrowseComponents`, `BrowseCards` and a
lazy grid or list presentation from measured viewport width and font scale:
100dp minimum poster columns with denser 3-column phone and multi-column
tablet layouts, 144dp minimum columns for larger text, one full-width
accessible horizontal card per entry at accessibility text sizes, 2:3 poster
art and square music art, wrapped canvas captions, restrained hairline art
edges and scoped Card or Backdrop artwork with Port Light missing-art
fallback. One unified adaptive header carries back, title, muted type and live
item or show count, trailing refresh, filter and sort icon actions with
active badges and sort indicator, a compact segmented grid/list selector and
a horizontally scrolling removable active-filter rail; wide headers stay on
one row, narrow and large-text headers stack the same action group, and list
rows use compact canvas-captioned portrait thumbnails with a compact text
Load more action. Existing filter sheet rules, compound sort sheet, active
chips, filtered-empty clear action, transient refresh progress and compact
refresh recovery pinned between the header and the lazy content, compact
load-more recovery pinned above the navigation inset, and browse-to-detail
callbacks are preserved on the existing browse contract. Each compact
recovery row shows concise localized operation text while keeping the full
localized failure guidance as a polite live-region accessibility description,
and exposes a distinct 48dp retry target so simultaneous refresh and paging
failures keep both actions visible without scrolling while retaining media
space on 360dp English and Arabic at 200 percent text and compact landscape.
Load, retry, refresh and load-more guards plus
generation fencing keep page requests deduplicated and bounded, the grid
composes only visible entries, and scroll, query state and fixed Back/tab
restoration survive detail and tab switches. Full-shell preview evidence for
360dp and 411dp phone, compact landscape with insets, tablet portrait and
landscape, list mode, active filters, scrolled, long titles, missing art,
single and simultaneous compact refresh/paging recovery on phone, compact
landscape and Arabic RTL at 200 percent text, and Arabic RTL at 200 percent
text renders to `app-mobile/build/outputs/browse-previews`. Genre keys map to localized
labels with safe fallback; detail screens use Port Light placeholder heroes
and safe HTTP(S) trailer links. People detail, favorites, collections, genres
and smart playlists landed in M7; Browse/Favorites filter/sort controls and
People role/sort controls landed in M11; remote artwork transport landed in
M12.

Mobile item, show and season detail share a reusable detail presentation:
`DetailHeroStage`, `DetailHeroIdentity`, `DetailHeroLayout`, `DetailActionGrid`,
`DetailOverlayChrome`, `DetailStateScaffold` and `DetailLayoutMetrics`. A
full-bleed backdrop with a generous clear art window and localized theme scrim
sits behind the poster, title heading, compact hero metadata, overview and
actions; the backdrop height is derived from the measured viewport rather than
a wide aspect ratio so phones, wide tablets and compact landscape keep the
title, primary action and overview in the first viewport at standard text.
When an item has only a poster, the stage and identity share that path and
one Backdrop rendition.
The loaded screens replace the generic top bar with `MarinerOverlayBackButton`: an
inset-safe, scrimmed 48dp Back control over the artwork, plus a compact title
chrome that appears only after scrolling while the LazyColumn moves details
below. The reading column stays bounded to the shared 720dp max width, wide
landscape poses identity and a narrower actions column side by side when
measured space and font scale allow, and secondary actions use quiet icon-led
actions grouped on a single tonal surface in one, two or three columns;
the last partial row expands evenly instead of stranding a single action, while
large text collapses to full-width full-label rows. Item detail keeps Play plus
the existing Download, Subtitles, Favorite, Add to collection and Watch
together callbacks, busy indicators and inline error live regions against the
same verified routes; show detail uses the same hero layout for its existing
Add to collection action and poster-led season cards (2:3 artwork with Port
Light fallback, localized title, season metadata and overview, one or two
columns from measured space, empty-season guidance); season detail uses a
parent show eyebrow, season/year/episode-count hero metadata and artwork-led
16:9 episode rows with the existing paginated loading, inline error and Load
more states. Episode rows show a progress bar and localized percentage
when the season page supplies watch progress, without a per-episode fetch.
Season cards and episode rows sit directly below the hero so
series selection stays visible on the first viewport where measured space
allows. The shared reading column follows with overview, genres, credits,
trailers, production companies and an adaptive one- to three-column metadata
panel. Episode details use the server episode number as an eyebrow or as the
title when the episode has no name. Short landscape
viewports at standard text switch to a deliberate compact detail layout that
keeps the first season card or episode row with its title, artwork and 48dp
target inside the safe initial viewport under system insets, while large text
keeps the regular stacked layout and natural scroll. Show detail hosts its
adaptive one- or two-column season rows directly in the parent `LazyColumn`
rather than inside one item, so long shows only compose and load posters for
visible rows. Episodes map the existing server `MediaItem` fields (backdrop or
poster artwork, year and overview) and open the existing episode detail route;
no playback action is invented for shows or seasons. Season metadata binds the
existing `ShowDetail` and `SeasonDetail` contract fields without API changes.
Hero metadata uses the existing year, runtime, content-rating and network
fields (still honoring the `showRatingText` capability), and seasons and
episodes use collision-free stable identity lazy keys with an explicit
occurrence suffix on every item, so arbitrary server ids cannot collide and
insertions elsewhere never shift keys. Backdrop and poster each load once
through the shared bounded artwork loader, identical path pairs share one
rendition request, and missing artwork falls back to Port Light. Loading and
error states keep the shared top bar scaffold, retry action and localized copy,
and all detail view-model request fencing and duplicate-load suppression are
unchanged.

Cast and crew use independent horizontal lazy lists, initially limited to
eight and six people respectively. Expanding moves to the first additional
credit. Each visible card uses the supplied `headshot_url` with the shared
Avatar rendition and initials fallback. Only a parseable `person_id` opens
Person detail. The active tab owns the person page, so Back restores the
title's saved list positions and disclosure state. Credit IDs can repeat
across roles and are never substituted for person IDs.

M3 Playback adds pure Android Media3 rules in `core:playback`: direct-vs-HLS
planning from verified technical info/capabilities, progress-save throttling
and completion thresholds, playback phase state machine, and a Media3 boundary
that uses `PlaybackMediaRequest` scoped headers or a scoped OkHttp data source.
`core:api`'s `mediaHttpClient()` re-evaluates credentials/locale headers on
every request and redirect hop so Media3 playlists/segments never carry
bearer/device tokens cross-origin or outside the configured mount; static
header delivery is limited to local/tests. Pinned Media3 unstable APIs are
opted into explicitly with AndroidX `@OptIn(UnstableApi::class)` only on the
`core:playback` Media3 adapter declarations that use them, with no module-wide
opt-in, lint exclusion or baseline; public subtitle models keep Media3 role
flags annotated with `C.RoleFlags` and preserve role combinations such as
hearing-impaired `ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND` alongside default and
forced selection flags. The app playback route opens from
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
server may reuse a session ID. `PlaybackSessionResources` keeps the session
ID, client ID and cleanup operation together in an immutable `HlsReader`.
Only the attached reader can release its preparation, so a late callback
cannot detach a replacement with the same server ID.
`NativePlaybackSettings` publishes the attached Media3 player's supported
tracks, actual selections, speed and available resolution caps. Each action
requires the current option instance and unchanged track snapshot. Audio and
text overrides are independent and belong to that player. Speed and resolution
limits survive player replacement until the next item. TV and mobile downloads
use native text tracks; mobile streaming keeps its server subtitle controls.
Automatic foreign-audio captions follow the selected audio language when
known, falling back to probe metadata. Manual choices remain authoritative.
These settings do not mint readers, seek, or change the progress session.

`Media3PlayerEngine` in `core:playback` owns the player, surface, transport
and timeline for both shells. Mobile adds local file playback, volume
preferences and typed server error codes. TV uses HTTP status alone for
server failures. The factory releases a player if preparation fails or is
cancelled. If a callback replaces it during preparation, the engine releases
only the superseded player. Listeners belong to one player. Release detaches its surface
and clears queued callbacks. `PlaybackEngineEvents` in `core:playback`
exposes a coroutine Flow. Each active collector buffers up to 64 events
in order. On overflow, the oldest transient state yields to newer events.
If only terminal events remain, transient updates are ignored and a new
terminal event replaces a duplicate by folding it into the first event of
its kind (ended, unauthorized, missing or other failure). The first error
payload and the number of combined failures are retained.
TV defers reader startup while the Activity is stopped. It detaches the
previous reader before canceling its attempt so a synchronous replacement
keeps its own player and reader.
The controller captures the timeline and releases the failed attempt before
publishing failure, because an observer can retry immediately.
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

## Server 0.6 viewer preferences and navigation

TV device sign-in keeps the private polling credential in memory. Only the
public code and verification address reach the screen. The TV renders the
address locally as a QR code (ADR-016). A narrow layout or address longer
than 256 characters retains manual entry. The TV observes the
server polling interval and expiry. SessionStore checks the sign-in generation
before accepting the bearer. Password sign-in remains available.

Mobile list screens retain loaded pages and scroll state on Back. Stale
windows refresh together after 60 seconds; a favorite change invalidates the
affected listing earlier. TV grids, Search and season episodes use forward
focus movement to request more rows. Short or filtered pages can still offer
explicit paging. Both shells keep recovery available after an append fails.

The profile sets the save and completion percentages. Mobile caches the
viewer settings for offline starts. TV bounds the initial preference read
to two seconds, with 5 and 95 percent defaults. Home refreshes on acknowledged
progress. Preferred audio uses player language preferences for native tracks
and the server's absolute audio index for supported HLS sessions.
Automatic zero-position samples during startup cannot claim a replay, even
when the profile allows saving from zero. Explicit seeks remain eligible.
An offline read or conflict can legitimately report a completed title with
zero position and duration after a manual decision without a known duration.

An eligible item detail supplies a read-only watched snapshot. While the
detail is visible, each shell checks for changes every 15 seconds because
v0.6.0 has no watched-change event. Reads serialize with edits, create no
playback launch and back off to two minutes on repeated failures. Both shells
submit explicit watched and reset actions against the observed viewer and
revision. A conflict requires reconciliation before a new decision. Reset
clears current progress while preserving lifetime plays. Neither a status
lookup nor a manual decision registers a playback launch.

`EpisodeNavigation` owns adjacent episode lookups for one online solo item.
The episode drawer requests presentable season rows. Progress is fetched
once per visible page through the snapshot endpoint. An unavailable snapshot
does not imply an unwatched item. The forward lookup is shared with Next Up.

## Playback synchronization

Mobile and TV share `OnlinePlaybackProgress`. Each intentional online start
requests one launch. Replacement HLS readers reuse that launch and honor the
server's read-only transport flag. An uncertain launch falls back to reading
the snapshot without writing until a fresh start. Only an explicit missing
endpoint permits legacy progress writes. Saves carry the viewer and observed
revision. Retries reuse the same mutation ID and payload. A conflict retires
the writer, and replay requires an observed completion.

## Offline storage

`core:offline` owns the Room database and download index (schema v5 with
non-destructive v1->v2->v3->v4->v5 migrations and exported schemas), keyed by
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
Downloads waits for the cleanup check before observing the local catalogue.
Download Options waits for the first local snapshot before accepting a
submission. A purge stops row observation and invalidates outstanding results
without allowing a second submission until the first returns. A foreground
transition during a sync schedules one follow-up refresh.

`OfflineDownloadTransfers` ties worker progress, publication and rollback to
the staging attempt, even when a retry uses the same download ID. The index
records the destination before rename so purge can find unpublished bytes.
Only `READY` rows expose playable files. Deletion records intent and clears
playback state in one transaction. Remote cleanup runs outside the mutation
lock so session expiry can purge locally. Completion rechecks the deletion
marker before touching the row or file.

The app mobile offline runtime (`OfflineModule`, `SessionOfflineDownloadsGateway`,
`ScopedDownloadFileTransport`, `OfflineSessionHooks`) streams download artifacts
through the core:api scoped Media3/download transport, mirrors server metadata,
polls active preparations for the Downloads UI, confirms session ownership
around commits, and verifies response user IDs. `DownloadsRequests` runs
refresh, item actions and local playback checks for a captured session.
`DownloadsViewModel` owns polling and publishes results only if the account
and session generation still match. Persisted work stays account-scoped.
Each transfer captures the sign-in at execution time, and remote cleanup
retains the initiating sign-in across the repository lock. Expiry checks
that generation under the session store lock. Cancelling the download reader interrupts
only its own HTTP call. The reader closes the stream after the blocking call
unwinds, so cancellation cannot drain a response concurrently with a read.
Downloads UI exposes list
states/progress/expiry/metadata, server-vs-local cancel/retry actions, pending
purge messaging and options selection. Prepared copies remain the default
when available. Originals use the authenticated item endpoint, a local
transfer ID and the same private file store. The persisted `isOriginal`
flag defaults to false for existing rows. The worker reads it from the
validated row. A server preparation list cannot identify or expire originals,
and deleting one never sends a server job deletion. The server provides no
original expiry or device playback guarantee. Export is unavailable.
Local offline playback
reads local resume state without network calls, persists progress/completion
locally, falls back online when a
copy is missing/expired/deleted, and releases access on sign-out/account
switch/purge.

`OfflineDownloadMetadataMapper` converts server expiry from Unix seconds to
milliseconds before Room storage, scheduling and display. A missing deadline
or the server's never-expire sentinel means unlimited lifetime. Refreshing
Downloads replaces stale deadlines and requeues eligible copies previously
marked expired.
While Downloads is visible, one timer updates the list at the nearest
expiry without contacting the server. Returning to the screen rechecks
deadlines. Play validates the copy again and distinguishes an expired
download from a missing file.

For prepared fragmented MP4s, `LocalMediaExtractors` preserves Media3's
per-track seek index. When the index has no duration, `FragmentDuration`
reads the movie and final fragment metadata on the loader thread, with a
1 MiB limit per box. Unsupported layouts keep Media3's original seek map.
If duration remains unknown, mobile saves the position locally and waits
for a measured duration before queuing progress for the server.

Room saves local progress and pending updates atomically. Migration leaves
existing resume rows local. Download refresh records the server revision;
without a known revision, only an untouched server history (revision zero)
can accept queued progress. Connected WorkManager jobs retry the same request
before sending a later completion. A changed server history retires pending
writes without erasing local resume. Servers without sync keep progress local.
When mobile Home has no retained content and the connection fails, it shows
unfinished, playable copies for the active viewer. Authorization errors never
trigger this fallback.

M5 Player Extras adds subtitle selection/management, markers/chapters/skip
windows, trickplay scrubbing previews and next-up. Pure rules in
`core:playback` cover subtitle selection/VTT timing/overlay cues, marker
selection/skip windows, trickplay manifest/tile lookup, next-up eligibility and
side-loaded subtitle boundary capability. The mobile app renders selected
servable WebVTT through a custom Compose overlay driven by content position
(engine position plus HLS anchor/direct resume mapping, or parked absolute
content time when detached) with scoped bounded VTT
fetching, separate user-choice vs effective forced-track state, background
subtitle discovery without blocking playback and queued burn-in changes.
`PlaybackSubtitleRenderer` owns discovery and overlay jobs, parses WebVTT off
the main thread and compares the effective track with the active HLS source.
Changing to or from a burned-in track rebuilds HLS at the current position
with or without `subtitle_track_id`. Subtitle management (search,
preview, download, delete) is reachable from playback/ItemDetail, refreshes
active playback through a scoped change signal and keeps 401 expiry fenced by
session generation, item and operation. Starting another search cancels the
previous preview. Replaced requests check cancellation before publishing
results or handling errors. Playback lifecycle ownership survives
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
account switch. A new sign-in by the same user also starts a fresh viewer
stream. The previous stream cannot publish events or expire that login.
Artwork and SSE transports register responses for cleanup before returning
from the IO dispatcher so cancellation cannot strand an unread response.
Each Party subscription reads room detail after opening while events continue
to arrive. A newer room revision supersedes a stale read. Transient failures
retry after 1, 2, 4 and 8 seconds, then expose manual retry.
If a live playback control fails while the stream is connected, the client
cancels any older room read and requests fresh detail. It never resends the
control automatically because the server may already have applied it.
Party discovery has a session-fenced shared store with visible
5s/30s polling, Home Watch together entry/active-room spotlight and ItemDetail
Start/Join party actions for eligible items only. Profile edits preserve
the current sign-in's last confirmed room. Cancelling a refresh clears
its loading indicator without discarding that room. Discovery, lobby, live
and leave requests retain the originating sign-in through expiry handling.
The lobby renders seat/presence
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
re-fetches/resyncs. Recovery and foreground refresh share one resync that
discards snapshots superseded by a newer room revision. Each playlist
attachment has its own identity. Engine callbacks apply only to a prepared
attachment, so an old end event cannot stop a pending replacement.
Closing/leaving executes POST /leave through an
application-scoped dispatcher so navigation/store clearing cannot cancel it.
Mapper/decoding failures stay in typed MarinerError.Decoding, 409 conflicts use
a generic localized party conflict message, and all strings are in six locales.
Live and lobby badges, selected shared-subtitle rows and unread chat counts use
the resolved Port Light action pair, while party accent labels and indicators
use cached `PortLightForeground` so selected, live and custom themes stay
contrast-safe without per-row scans.
Activity shell and TV party surfaces remain deferred; Home start invitations
landed in M11, Devices and Sessions management landed in M8 Account and remote
artwork/avatar transport landed in M12.

M7 Discovery Breadth adds Favorites, Collections, Smart Playlists, Genres and
People. `core:api` exposes the 24 M7 endpoints with verified DTOs/fixtures and
source-compatible positional constructors; `SessionDiscoveryBreadthGateway`
wraps them with account fencing, typed `MarinerError` mapping and a shared
`DiscoveryBreadthGateway` seam. Search, Browse, Favorites, People, Person,
Genres, collections and smart playlists share `DiscoveryBreadthRequests`.
It checks account and sign-in generation before
dispatch, between dependent calls, before publishing and before handling
expiry. Discovery and detail requests pass the original generation to the
store for an atomic expiry check. Replacing a collection page read does not
cancel independent writes.
Favorites removals survive page refreshes. Person records and credits load
independently within the same session.
Mobile item, show and season screens use `DetailRequests` to cancel work
when the destination or sign-in changes. Episode paging, favorite changes
and party actions each replace only their own request.
The collections membership probe enforces XOR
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
People and Genres share `DirectoryGrid` for adaptive columns. People
role/sort controls landed in M11; a manual grid toggle remains unavailable;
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
sign-out. `AccountRequests` cancels work when the account or session generation
changes, including a new sign-in by the same user. `AccountEditor` owns form
updates and `AccountSections` replaces superseded inventory reads.
Account, Preferences and discovery share `SessionExpiryDispatcher` to
handle expiry once per binding outside the canceled request scope. The
store checks the original sign-in generation under its mutation lock.
Mobile `expireIfCurrent` shares that check and storage error handling with
detail, offline, Party, playback and subtitle requests. Queued playback
progress retains the login that started it, while local progress stays
keyed by server and account.
The Account screen owns independent profile, edit-profile,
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
reset and submit per key, and keeps safe defaults on load failure without
blocking app or playback. `PreferenceSession` checks the account and sign-in
generation before preferences and onboarding dispatch requests or publish
results. A reload after reset preserves changes confirmed on other rows
since the read started. The screen renders visible sections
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
resume, and restart for online and offline playback. `PendingResumePrompt`
holds the resolved attempt and supplies the displayed position. The first
choice consumes it. Prompts stay paused in the background and use the latest
preference on return. Retry
after seek/reanchor/runtime failure uses current absolute/saved position.
Default volume applies to standard and party engines actively with clamping.
Subtitle auto-selection matches Apple/Web inputs (mode, preferred language,
prefer forced, selected or probed audio language; no production device-locale fallback),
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
Account-only. TV discovery, Home, Account and playback capture the sign-in
generation before a request.
`SessionStore` checks it under the mutation lock before expiring a session.
Legacy callers without a request fence capture the generation at dispatch.
A new sign-in clears retained destinations and queued focus even for the same
user. Profile edits preserve navigation. Activity-scoped `TvNavigationViewModel` retains the back stack
with shared saved-state-aware per-destination owners (`DestinationScopeStore`)
and SaveableStateHolder; TV surfaces
cover Login, Home shelves (Featured/Continue Watching/Up Next/Favorites/
Recently Added and libraries empty-state distinction), Libraries/Browse with
paging, Item/Show/Season detail (missing-item play disabled), paged Search
with linked people, Account/sign-out confirmation, and direct/HLS playback.
TV Libraries reuses artwork already cached for recently added titles in
each library. Category glyphs identify libraries on a cache miss. Opening
the list adds no artwork requests.
TV Home distinguishes an unconfigured library from a feed with no highlights.
In the latter case it directs viewers to Library. After playback closes,
`TvPlaybackChanges` signals the active account once queued saves settle and
a write has succeeded. Home waits for any earlier fetch before refreshing
the retained feed, keeping focus while it loads.

TV Home uses lazy vertical shelves and lazy horizontal rows with stable keyed
shelf/card identity (disambiguating duplicate keys without renaming real ids);
lazy composition keeps poster requests bounded to composed cards as shelves
enter view. `TvBrowseGrid` owns the focus registry for both library and entry
grids. `TvLibraryKind` resolves type aliases for the category glyph, accessible
label and count. Library navigation cards need no artwork requests. Only
composed cards retain requesters. Returning from a library uses
the saved index when the identity still matches, otherwise it locates the
library by ID and scrolls it into view before requesting focus.

Home shelves use `TvHomeCard`. Search and Browse entries use `TvMediaCard`.
Both share `allocateMetadataWidths` and lead with 16:9 artwork. Titles reserve two bounded
lines with ellipsis, subtitle and metadata share a single readable row, and
progress overlays the artwork edge so short and long titles keep identical
card heights. Text line slots are measured from the actual styles and content
instead of hand-multiplying line heights so nonlinear font scaling stays
exact, and subtitle/metadata allocation is adaptive so a short year keeps its
natural width and leaves the remainder for full duration or watched metadata.
Cards use a tonal container with no idle outline, keep the full untruncated
title and open action in the accessible name, preserve missing-art placeholder
and progress semantics, and retain the four-dp Port Light focus ring without
scaling or reflowing cards. Geometry and preview tests cover short and long
titles at normal, 150% and 200% text, plus RTL Arabic bounds and metadata
allocation at 150% and 200%.
`TvHomeFocusState` saves only the target identity. Lazy row states, focus
handles and pending requests belong to the current composition.
TV navigation clears the ViewModel and saved state of a popped destination
before publishing the shorter stack. This prevents an immediate reopen
from reusing the old owner before Compose renders the pop. Rail switches
reuse encoded stacks whose routes have not changed.

Focus is restored by shelf/card identity across content reorder, Back and
Activity recreation, falling back to the first card of the same shelf, then
the same card in another shelf, then the first card. Focus ownership preserves
top navigation/refresh focus through background updates, invalidates pending
targets removed mid-navigation, handles queued rapid D-pad moves into
uncomposed shelves, and keeps vertical scroll stable on horizontal same-shelf
moves (including RTL and clipped large text). Deliberate rail focus is shared
with active content so late or changed Home shelves never steal focus from the
rail, while initial feed focus and Back focus identity still restore and
pending Home focus requests are dropped when the viewer deliberately moves to
the rail. Opening an item, show or season from content reserves focus for
the incoming screen while the previous screen is disposed. Entering content
or moving along the rail clears that reservation.
Returning from a Home-stacked detail, a nested show/season/episode detail or
playback marks a content focus restore so a transient rail fallback while the
old route is disposed never claims deliberate rail ownership and blocks the
saved hero, card, season or episode identity; explicit D-pad rail moves still
own deliberate focus. Back from a tab root preserves deliberate rail focus
until the viewer enters content. Back from a Search result can restore the
previous Home card directly. Search blocks downward exits at its bottom
edge while allowing movement to People and Load more.
When the viewer moves from the rail back into content, the shell
hands entry to the active screen's registered identity-aware focus handler
instead of relying on nearest geometric focus search, so Home returns to the
remembered shelf and card (scrolling lower offscreen shelves into view with the
same reorder and removal fallbacks) in both LTR and RTL, while rail navigation
or background updates before that entry settles still prevent unsolicited
focus theft. Adaptive multi-column Library and Browse rows resolve horizontal
D-pad moves to the adjacent item in the same row before the shell can consume
the toward-rail arrow, in both LTR and RTL and with the row edge handing off to
the rail. TV tokens use custom
token-styled focusable surfaces and remote D-pad/center/Back handling with
explicit initial/fallback focus per screen/state, Account Back cancelling
sign-out confirmation and Browse/Show/Season focus restoration; Compose for TV
dependency is retained for platform compatibility. `TvLoginFocus` derives
initial focus from the restored sign-in step. Editing intent stays in the
composition so restoring focus does not reopen the keyboard.
TV sign-in reserves the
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
TV playback exposes Android media controls through a framework `MediaSession`.
The session reports content time and title, keeping private stream addresses
out of system metadata. Remote commands use the same seek and playback
controller as the on-screen controls. When another app interrupts audio,
on-demand video waits for explicit Play before resuming.

Each TV playback attempt owns one job for preparation and collectors.
Marker reads belong to the item across attempts. Both shells share marker
decoding and bounded polling in `core:playback`. TV waits for Ready and pauses
polls while parked. Missing or disabled markers leave the controls unchanged.
TV follows the server 0.6 web player's lead times (five seconds for intros,
30 for credits), preferring credits on overlap and preserving post-credit scenes.
Selections recheck the active response and seek on the absolute content timeline.
`TvPlaybackHlsReader` retains its client ID for 503 retries and allocates a
fresh one on replacement. Cleanup checks the account and targets the original
client ID even if the server reuses the same session ID.
Config/Activity recreation does not close playback (`isChangingConfigurations`
guarded, close only on explicit Back/Close, dispose on ViewModel clear).
Malformed or unsafe server IDs/body responses map to typed localized errors
rather than crashing; detail identity is validated before navigation/playback.
TV intentionally requests no HDR by default (empty HDR/high-bit-depth
capability sets); `delivered_mode` is ignored with no tone-map notice. Deferred
TV scope in M10: subtitles/burn-in, trickplay,
next-up/autoplay/finish, resume ask/restart/preferences/volume, account
management beyond sign-out, offline downloads, favorites/collections/genres/
people/smart playlists, parties, music/album UX and runtime interface-language
boot (remote artwork landed in M12).

TV remote-first shell slice replaces the Home top bar destination buttons with
a persistent compact start rail for Home, Search, Library and Account. The rail
is icon-first while browsing, expands over a scrim without reflowing content to
show every localized destination label together, keeps the Port Light mark and
icon column anchored, and draws a single Port Light focus ring only on true
focus. Selected destinations carry a quiet filled tint, a slim Port Light
marker and selected semantics; unfocused inactive icons stay unboxed. The rail
hides during immersive playback. Each rail destination
owns a retained back stack, view-model scope and saveable state; selecting
retains stacks, reselecting pops to root, Back pops then returns Home from a
non-Home root, and sign-out or account switch clears every entry. Legacy
single-stack saved navigation state migrates immediately into owning rail
stacks. Rail and content D-pad directions mirror for RTL, a responsive 5%
viewport safe frame combined with system safe drawing insets (never summed)
keeps rail brand, markers, rings, icons and labels inside overscan margins
and protects all four edges of Search, Browse and Account. The destination
selects its `TvContentFrame`: detail lists keep full-height scroll bounds
and apply vertical margins themselves, while Home draws behind the rail.
The shell passes its measured safe padding to Home for the hero, shelves
and signed-in identity, including loading, empty and error states.
`TvSearchQuery` keeps Back, the field and Submit in one row. The editor
owns in-progress text. Delayed state updates from typing cannot replace
newer edits; suggestions and external resets can replace the buffer.
Up from the field reaches Back. Both submission paths commit current text
and dismiss the keyboard. The TV Search query uses the explicit non-sensitive
`MarinerSearchTextField` and hands the toward-rail D-pad key to the selected
rail only at a native text layout line edge for an unmodified key with
collapsed selection and no composing input, so mixed Arabic/Latin, trailing
whitespace and cursor moves stay in the field, and Back dismisses the IME
before leaving Search with query and results retained. `TvSearchResults`
composes separate lazy rows keyed by title kind and ID or person ID. The
query scopes the saved shelf position and focused index. People open the
same person destination as cast and crew. 150% text stays
bounded, and reduced-motion observation
is shared through `MarinerTheme` so rail expansion snaps and TV focus scaling
is disabled when the system animator scale is zero. Home removes the duplicate
top navigation while keeping Refresh, loading/error/empty focus handoff, lazy
shelves and focus identity restoration across detail/playback, tab switches and
Activity recreation. Rail focus ownership is deliberate only after a remote or
semantic move, not the shell's initial selected-destination autofocus, so the
first loaded Home feed still takes initial focus while later rail focus stays
protected. Cinematic TV Home promotes one lead card from the existing `/home`
response: playable Continue watching with progress, else playable Up next,
else an eligible Featured show or playable item. The hero renders backdrop art
(or poster fallback) under an original dark vertical and reading-edge scrim
mirrored for RTL, with a localized source label, a bounded title,
concise metadata, progress percentage and rounded-up remaining minutes when
known, and Resume/Play plus Details actions using the existing playback and
item/show routes. When focus moves to a card in the first shelf, the backdrop,
title and metadata follow that card. The preview reads only the cached Card
rendition and hides the lead item's actions. It checks again on card delivery
or session replacement, even when the namespace and path are unchanged.
Moving Up restores the lead item and its
actions. The promoted card is removed from its source shelf so its
artwork is requested once, while remaining shelves stay lazy, bounded and
keyed with stable focus identity. TV Home uses the 10-foot `MarinerTvTypography`
and `MarinerTvSpacing` Compact/LargeText/Standard tiers in `core:design`,
chosen from the measured viewport height and font scale, with no raw sp/dp
values in TV screens. The compact tier keeps the hero chrome and first shelf
inside the shell's 5% overscan safe frame on short viewports, the dedicated
large-text tier tightens vertical rhythm and card width so 150% system text
stays readable while the first shelf still fits, and long hero titles ellipsize
at two lines (one line at 150% text) with the full title retained in semantics.
TV Home replaces the TV 30% bring-into-view pivot with a safe-frame spec,
deliberate lower-shelf landing geometry and a matching trailing content inset:
explicit vertical D-pad, Back and rail returns bring the whole focused shelf
(heading and card row) inside the shell's 5% overscan safe crop, including
metadata, focus ring and the final shelf, while same-row horizontal moves keep
vertical scroll position and stay inside the safe end edge in LTR and RTL.
Down at the final shelf stays on the current card with no scroll or rail
opening, while Up, horizontal moves, intentional toward-rail entry and Back
retain their behavior.
`TvDiscoveryRequests` cancels superseded requests and checks the account
before publishing Browse, Search and detail results or routing expiry. Browse
keeps library refresh independent from entry paging. Each page advances by
the server window before removing duplicate card identities. Search uses
the same page mapping for submission and pagination. `TvDetailLoader` owns
title identity and retry for item, show and season routes.
Season detail retains its metadata while replacing or
appending an episode page. A refresh cancels any in-flight append and clears
its busy state. TV item, show and season detail share a measured cinematic detail frame using
the same 10-foot `MarinerTvTypography` and `MarinerTvSpacing` tiers, including
row and section title tokens and detail content/feather tokens. The frame
reserves the 5% overscan safe crop, centers a bounded reading column, pins a
quiet directional Back arrow at the start safe edge over a protected top scrim
and keeps one accessible focus ring. The item Play action uses the resolved
Port Light action pair, secondary load-more and retry actions resolve readable
content over their scrim, disabled actions keep muted tonal content, and
focused actions draw one high-contrast two-band ring inside the existing edge
band without moving geometry: a light ring over a dark separating inset on
dark themes and the opposite on light themes, using the cached `FocusRing` and
`FocusRingSeparator` tokens resolved once per snapshot against every semantic
surface; episode number labels use cached `PortLightForeground`. Heroes render backdrop art with
directional feathered scrims that darken the start-side copy, mirror in RTL,
feather into the canvas at the bottom and leave the opposite focal art vivid;
a poster card anchors beside one cohesive start-aligned copy column carrying
the title, metadata, genres, short unlabelled synopsis and actions, paired only
when backdrop and poster are distinct paths, with a bounded Port Light
placeholder when artwork is missing. Hero metadata and genres are not repeated
in the lower Details rows; when the hero synopsis overflows, a full Overview
section remains reachable below the seasons or episodes. Item detail keeps Play
as the initial focused action (or Back when missing) and pages lazy
overview/metadata/credits through the non-activating reading area; show detail
focuses the first season and season detail focuses the first episode, with
lazy keyed season and episode rows, inline retry/load-more states, localized
season numbers kept for custom-named seasons without repeating localized
default or blank names (including missing years and specials), and
identity-aware focus restoration across Back,
playback and rail return. Nested detail Back restores the saved season or
episode directly by stable identity without an extra rail step, preserving the
restored lazy-list scroll and exact focused row bounds when the target is
already laid out, scrolling only for offscreen targets, waiting for async
season/episode loading, and falling back deterministically to the first
available row when a saved target is missing. Show and season detail also
enter the reading area from their last choice to page lower metadata and
credits. Up retraces the distance actually paged and restores the last focused
season or episode without passing earlier choices. Season rows with no artwork
reuse the show's art. A poster-only detail hero fits the poster beside the
copy. Wide Browse, Search and episode cards fit portrait images by decoded
dimensions. Search remembers the title's kind and ID across Back and uses the
saved index when the shelf order is unchanged. Season and episode artwork,
cast/crew headshots and detail hero images are requested only for composed rows
and cached by the scoped bounded image loader, with no new server endpoints,
DTOs or actions. `TvDetailListFocus` waits for the requested lazy row to attach rather than
restarting restoration as unrelated rows enter the viewport. The shared
`TvDetailList` keeps item, show and season cast and crew headings grouped with their
first row and measured against the rest viewport so each section stays
whole inside the 5% safe frame together with its first credit or moves
entirely below the fold instead of showing a clipped heading at rest, while
the inline synopsis remains unlabelled and lower reading paging and
accessibility stay intact. Credits group distinct roles by valid person ID
within each section in billing order. The lazy list lays out one to four
credits per row according to width and font scale. The signed-in shell links
credits with a valid person ID. The remote moves across rows in reading
direction and Back restores the section and person. The list saves its scroll
position together with synopsis overflow and heading spacing so a visible
credit stays in place when the layout is unchanged. Repeated visits to the
same title through a filmography have independent saved state and owners.
`TvPersonDetailViewModel` checks the profile identity before requesting
offset-paged credits through `SessionTvGateway` and `TvDetailLoader`.
The person header keeps the headshot, name and credit count while a failed
page retries. The Browse grid opens existing item and show destinations.
Lower-shelf landings use one measured inter-shelf spacing of at least the
viewport's top safe inset for layout and scroll offset alike, so the heading
lands at the top safe edge with the shelf item starting at or above the
viewport and hero controls and the previous shelf leave completely even on
standard and taller viewports; the scroll offset floors that measured
rounding so a heading never crosses above the safe start. The trailing inset
is measured from the final lower shelf's content height, so it only fills the
viewport below that shelf at its landing and taller content shrinks it
naturally, leaving zero- or one-shelf feeds with only the existing safe bottom
padding and preventing manual or accessibility scrolling past all content.
Each shelf heading is also measured against the rest viewport: a heading that
intersects the viewport but would be clipped by the safe bottom gains only the
measured top spacing needed to sit completely below the fold, while headings
already safe or below the fold stay unchanged and the shelf landing and scroll
offset account for that same measured spacing. Large-text shelf spacing uses
the same measured safe-inset rhythm instead of an oversized gap, keeping the
next heading whole inside the safe frame or below the fold while focus lands
safely. Progress cards prioritize the complete localized watched percentage
over the year when the overlay row is width-constrained, wrapping the
percentage at most to a second line rather than shrinking type, dropping the
visually lower-priority year, and keeping the full year and percentage in the
card's accessibility state description. Already-safe hero, Refresh,
first-shelf and rail-return geometry does not move, initial hero focus keeps
the signed-in chrome, Refresh and hero title in the safe frame, and shelf
spacing keeps the next heading from peeking as a clipped sliver above the safe
bottom. Refresh failure notice spacing tightens so the first shelf heading and
metadata stay readable without screen-edge text slivers, while unfocused
artwork peeks below the fold remain scrollable content. Partially visible shelf
cards keep their natural artwork width. Two-line captions and interactive
and accessibility targets fit the visible horizontal slice inside the shelf
viewport, so peeking card bounds never cross
the horizontal safe edge in RTL or LTR and focused cards still land and
activate fully inside the safe crop without moving already-safe geometry. The directional hero
scrim protects the full wrapping copy column over bright wave artwork while
leaving the focal end vivid and full-bleed, and one quiet closely fitted round
backdrop behind the loading label and Refresh keeps the single Port Light
focus ring at least 3:1 and the loading text at least 4.5:1 against its
adjacent surface without moving the action's safe-frame geometry or stacking
additional frames around it. The primary hero action uses the resolved Port
Light action pair, the secondary hero action resolves readable content over its
scrim, and focused actions draw one high-contrast two-band ring inside the
existing edge band with no geometry jump: a light `FocusRing` over a dark
`FocusRingSeparator` inset on dark themes and the opposite on light themes,
using cached snapshot tokens so no per-card contrast scan runs. Rendered focus
tests check the actual focused-versus-unfocused delta at known ring positions,
complete perimeter coverage and contrast against the adjacent surround, with
paired focused and unfocused full-shell proof images and measurements rendered
to `app-tv/build/outputs/action-contrast-previews` across embedded and
production server dark/light, bright photo, missing art and low-contrast
custom themes. Focus identity covers hero actions and
shelf cards across detail/playback Back, rail return, shelf reorder/removal
and Activity recreation, refresh stays reachable and focused with a stable
focus target and ring in both hero and no-hero layouts while busy without
repeating requests or moving when the loading announcement appears, exposes
Loading state and live-region semantics, never steals focus after deliberate
clear, header disposal or navigation during Refresh, keeps focus through
success, failure and background updates, late Home data never steals deliberate
rail focus, and reduced motion keeps the focus ring without scaling or geometry change.
`TvFocusableSurface` keeps a single native clickable focus target with
`focusProperties { canFocus = true }` for TV remote focus rather than stacking
an extra `focusable()` node and key-up handler beside `clickable()`; that
duplicate pair let a remote Center key-down shift focus into the inner
clickable target, dropping the ring and focused semantics while loading and
after completion even though later keys still activated the button.
Missing
artwork falls back to Port Light in the hero and cards, and LTR/RTL preview
evidence is rendered to `app-tv/build/outputs/tv-home-previews`.

Both players use `core:design` for contrast-checked media colours, gradient
backdrops, loading indicators, jump glyphs and the directional timeline.
TV owns remote input and idle scheduling in `TvPlayerRemote`, with separate
header, status and transport composables inside the overscan-safe frame.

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
`DiscoveryListingViewModel` owns query edits, account observation and
expiry handling. Each listing supplies its initial sort, layout and endpoint
mapping. `BrowsePager` owns a replaceable request and checks cancellation
and live account identity before publishing `BrowseState` or handling expiry.
Person records load independently of credits. Favorites removals survive
refresh, invalidate an overlapping append and restart any pending refresh
against the updated list. Both shells use `core:api`
`ListingPage` to advance before filtering or deduplication. Browse, Favorites
and Person credits honor cursors; collection, genre, playlist and mobile
season details use row counts only. TV seasons, People and Search prefer
the server's positive limit, falling back to row count. Search counts only
media toward that fallback. The rule editor uses the same actions for filters and saved
smart playlists. On all three filterable listings,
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
uncached. Both shells delegate boot, catalog, selection, expiry and lifecycle
decisions to `ThemeCoordinator` in `core:session`. Its `AccountThemeCache`
serializes writes and discards late startup reads after an account reset.
Theme requests and queued cache writes belong to the sign-in that started
them. Both shells pass that generation to the session store for an atomic
expiry check. Signing back into the same account preserves the cached
palette while the coordinator revalidates it.
The shells supply localized errors, session and account access, and palette
callbacks. `core:design` owns token parsing/alias-cycle resolution, embedded
dark/light baselines, state-backed `MarinerThemeRuntime` driving all existing
`MarinerPalette` call sites to recompose without per-screen changes and a
complete Material3 ColorScheme mapping (surface/onBackground/surfaceTint,
inverse roles, containers and fixed/fixedDim/onFixed/onFixedVariant roles)
with fallbacks/contrast tests. Account Appearance on mobile and TV loads the
catalog only after boot settles and engineEnabled, records a per-scope loaded
flag so an empty 200 catalog or a failed request never auto-retries, selects
Server default or a profile theme via setTheme with session profile fencing,
localizes nine built-in theme names/descriptions in six locales while
uploaded/unknown keep server text, keeps explicit retry and mobile refresh
forced, fences stale catalog responses across account switches, and refreshes
boot on foreground after a cancelled post-PUT refresh. `showRatingText` capability is honored in mobile/TV detail metadata.
`core:design` owns the avatar catalog and circular avatar rendering. Missing,
loading and failed portraits use the same centered initials or Port Light mark.
The artwork loader allows four concurrent fetches and two simultaneous
decodes, including at most one backdrop. It caps sampled bitmaps at 4,194,304
pixels and never upscales a smaller sample. Delivery checks the loader session
even if sign-out and sign-in restore the same namespace before the next frame.
`ArtworkSessionBinding` observes distinct sign-in generations in both
shells. A replacement login atomically installs its fetcher and evicts
cached and pending work even when the namespace is unchanged. Editing a
profile keeps the existing generation and cache. Both shells collect session
notices once and pair foreground and background theme callbacks with each
started lifecycle interval. Mobile uses the same interval for onboarding
and preferences while offline maintenance observes session changes separately.
Remote artwork uses the shared bounded loader (64 MiB LRU, 64 MP source
pixel cap, 10 MiB source cap, Card 800/Backdrop 1920/Avatar 256 maximum sides,
power-of-two sampling and aspect-preserving downscaling via AndroidX Core
`Bitmap.scale`, JPEG EXIF orientation through AndroidX ExifInterface 1.4.2
rather than the platform parser, bounded transient retry with Retry-After floor,
foreground/retry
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
the catalog/manifest; static `/avatars/{key}.webp`
assets stay outside the API catalog. Explicit M12 deferred gaps: layout roles
are parsed/exposed but not applied on Android; Collections overview and
SmartPlaylist list rows have no poster paths; offline Downloads rows have no
poster metadata; People grid remains unexposed; existing M11/TV deferred items
remain. `core:design` depends on `core:api` only for theme wire models (allowed
core-to-core per ADR-001, noted for future neutralization); mobile/TV theme
repository/loader/built-in copy duplication remains maintainability debt for a
future shared theme module. AndroidX Core and AndroidX ExifInterface 1.4.2 are
Apache-2.0 libraries compatible with the dual MIT/Apache-2.0 posture, within
the ADR-007 AndroidX baseline and pinned in the version catalog, so the
existing `androidx.` dependency allowlist guard covers them without a new ADR.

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
keeps the previous account. Once the encrypted write returns, sign-in finishes
remembering the address and publishing the new owner before propagating caller
cancellation. Restore metadata applies only to the snapshot it validated, so
a late response cannot overwrite a profile edit. A 401 still expires the
same sign-in generation after a profile edit. `SessionStore.signIn`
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
