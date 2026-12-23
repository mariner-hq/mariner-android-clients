# Android UX redesign

Working brief for the full Android UX redesign. This change is documentation
only; no implementation, builds or server changes land here.

User-reported baseline (not measured): Android phone/TV 3/10, Apple 8/10. This
document does not assign new scores. Approval is evidence-based against the
gaps and acceptance gates below.

Reference inspected for this brief:

- Android: current tree at `d990f49` (`app-mobile`, `app-tv`, `core/design`,
  `core/testing`, `docs/testing.md`, `docs/release.md`).
- Apple checkout: `/home/nouralhadi/Desktop/projects/Mariner/mariner-apple-clients`
  (`Mariner/App/RootView.swift`, `Mariner/Features`, `Mariner/Design`,
  `Packages/MarinerKit/Sources/MarinerKit/Design`).

## Current journey gaps

| Area | Android today | Apple reference | UX effect |
|---|---|---|---|
| Shell and navigation | `DiscoveryRoot.kt` hosts one shared back stack; every route is pushed over Home. Home, Search, Downloads, Account, Favorites, Collections, Smart Playlists, Genres, People and Parties sit behind the Home masthead or `HomeMoreSheet` (`HomeScreen.kt:155`, `HomeMoreSheet.kt:42`). There is no persistent bottom bar or tablet rail; Home is capped at `MarinerSpacing.maxContentWidth = 720dp` (`HomeScreen.kt:149`, `MarinerSpacing.kt:15`). | `RootView.swift:54` uses four persistent tabs (Home, Libraries, More/Favorites, Account), persists `selectedTab` (`:68`), shares one `HomeStore` (`:61`, `:132`) and resets on account change (`:37`). Each tab owns its own stack and retained state. | Destinations are buried, switching jobs loses place, and tablets are stretched phones. |
| Home | Masthead title plus Search/Account/More icons, text-first rails and cards with copy below artwork (`HomeScreen.kt:222`, `HomeSections.kt:98`, `HomeCards.kt:71`). No spotlight hero; `HomeContentMapper.kt:71` drops the existing `MediaItem.overview` and duration. Library chips and the More sheet are text-only (`HomeLibraries.kt:58`, `HomeMoreSheet.kt:226`). | `HomeView.swift:197` selects a spotlight from the existing `/home` feed (resume, up next, daily featured), renders `CinemaStage`/`SpotlightCardView` with backdrop, scrim, title, metadata, overview, progress and Play/Details, then artwork rails. Libraries use cover art (`LibrariesView.swift:60`); More uses poster art (`MoreView.swift:49`). | Home reads as a folder of lists instead of a place where artwork and playback lead. |
| First-run and sign-in | `LoginScreen.kt:96` is one full-width centered column with a 96dp mark, no bounded form width on tablet, no brand/form composition and only an error banner. IME actions and focus handoff exist (`LoginScreen.kt:125`, `LoginScreen.kt:167`), which is a good base. The welcome tour is a full-screen blocking `Dialog` with a numbered step circle (`WelcomeTour.kt:193`). | `LoginView.swift:46` uses `MarinerAdaptiveComposition` with original `PortLightHorizon` artwork and a bounded 480pt form; horizontal split requires measured width >= 540, height < 500 and a 300pt content column, and falls back to one column for large text (`MarinerResponsiveLayout.swift:35`). Fields use explicit keyboard/content types, focus chain, inline error block and loading action. `WelcomeTourView.swift:65` is adaptive and folds RTL arrows (`:235`). | The first screen reads as a form scaffold rather than a finished product. |
| TV shell and Home | `TvHomeScreen.kt:112` uses a top bar with Libraries/Search/Account buttons and a Refresh row inside the feed. Shelves are 16:9 cards with copy below (`TvHomeScreen.kt:245`, `TvHomeCard.kt:76`); no left rail, hero or 10-foot type scale. Focus identity restoration and lazy shelves are strong and must be kept (`TvHomeCard.kt:67`, `TvSignedInShell.kt:40`). | Apple is a phone/tablet reference, not a TV layout to port. Its art-led spotlight, rail hierarchy and focus-aware controls are useful patterns only. | TV feels like a phone app on a large screen; remote navigation starts in a top bar instead of a predictable rail. |
| Detail and player | Detail uses a generic top bar titled "Item" (`ItemDetailScreen.kt:82`) and stacks up to six full-width buttons equally (`ItemDetailScreen.kt:168`); the hero is a bordered 16:9 box (`DiscoveryDetailSections.kt:97`). Phone/tablet player keeps `MarinerTopBar`, and landscape splits surface and controls (`PlaybackScreen.kt:174`, `:206`), so playback never becomes a full-bleed stage. | `ItemDetailView.swift:252` uses a backdrop hero with poster, title, metadata, overview, primary Play and a 2/4-column action grid; downloads/subtitles/collections/party open sheets. `PlayerView.swift:10` is full-bleed outside tab chrome, with PiP, next-up, skip markers and subtitle fitting. | Hierarchy is flat and playback lacks the focus of the Apple client. TV playback already hides controls and handles media keys well (`TvPlaybackScreen.kt`), so preserve it rather than copy phone player changes. |
| Search | `SearchScreen.kt:86` is a pushed route with a text field plus a separate Submit button; there is no shell-level search entry or retained primary destination. | `SearchView.swift:40` keeps query, scope, settled results and scroll across pushes, debounces input, announces result counts and uses chips or an accessibility menu for scope. | Search is slower to reach and less settled across journeys. |
| Theme roles, motion, type | `ThemeLayout` is parsed and exposed but deliberately not applied to navigation, hero, cards, chrome, focus, motion or type (`MarinerThemeSnapshot.kt:13`, `ThemeLayout.kt:9`). Only party reactions read the system animator scale (`PartyLiveScreen.kt:157`); TV focus scale is unconditional (`TvFocusableSurface.kt:59`). `MarinerTypography`, `MarinerSpacing`, RTL support and 48dp targets exist and should be kept. | Apple resolves layout roles (`nav`, `hero`, `cards`, `chrome`, `focus`, `motion`, `typeScale`) across screens, uses semantic Dynamic Type styles and suppresses motion/transparency effects when requested (`CinemaStage.swift:33`, `MarinerComponents.swift:6`, `MarinerResponsiveLayout.swift`). | Server themes advertise layout roles Android does not render, and motion/type adaptation is incomplete. |
| Visual evidence | Tests are Robolectric JVM/Compose reachability tests; there are no screenshot, video or performance gates. `ShellWireFixtures.kt` intentionally sets `poster_url`/`backdrop_url` to null and performs no artwork fetches. The repo ships vector logo/icons only. `docs/testing.md` and `docs/release.md` explicitly leave installed-device layout and visual checks manual. | Apple has adaptive layout metrics, Dynamic Type, reduced motion/transparency branches and real artwork-driven screens. | There is currently no reproducible visual evidence to judge the redesign across sizes, locales or TV focus. |

## Product direction

### Phone and tablet

- **Persistent destinations.** Five native primary destinations on phone:
  **Home, Search, Library, Downloads, Account**. Use a Material 3 bottom
  navigation bar on compact widths and a persistent `NavigationRail` at tablet
  widths (>= 600dp). Same destinations and content on both; the rail replaces
  the bottom bar, not the information architecture.
- **Retained tab state.** Each primary destination owns its own back stack,
  view models, scroll position, search query and filters. Switching
  destinations retains all state. Re-selecting the active destination pops it
  to its root (or scrolls to top); Back pops the active stack, then returns to
  Home. Selected destination and per-tab stacks survive configuration and
  saved-state recreation and clear on sign-out/account switch, using the
  existing `DestinationScopeStore` pattern and session fences.
- **Artwork-led Home.** Lead with a spotlight hero chosen from the existing
  `/home` response: playable Continue watching, else playable Up next, else
  eligible Featured. Use existing fields only (`overview`, `backdrop_url`,
  `poster_url`, progress, title, year/show metadata). Show title, metadata,
  progress/remaining time when available, Play/Resume and Details. Follow with
  poster/wide shelves, art-led library covers and Watch together spotlight or
  invite. Keep existing refresh, error, empty, maintenance and party states.
- **Adaptive, not stretched.** Use a shared measured viewport composition for
  auth/first-run (brand + bounded form horizontally on short wide viewports,
  single column at large text), adaptive poster grids for tablets, bounded
  reading columns, and side-by-side detail hero/actions only when measured
  space allows. Apply existing theme layout roles (`hero`, `cards`, `density`,
  `chrome`, `focus`, `motion`, `typeScale`) with safe defaults; never break
  existing themes that omit roles.
- **Remove the Home More sheet as navigation.** Search, Downloads and Account
  become primary destinations. Favorites, Collections, Smart Playlists,
  Genres, People and Parties move to the Library hub. Refresh becomes a
  standard pull-to-refresh/action in Home and retry states, not a hidden sheet
  row. Account keeps Profile, Devices, Sessions, Stats, Preferences, tour
  replay and sign-out.

### TV (10-foot, remote-first)

- **Distinct TV shell.** Persistent left destination rail: **Home, Search,
  Library, Account**. Never use the phone bottom bar, phone sheets, touch-only
  controls or phone login column on TV.
- **Remote rail and focus model.** D-pad moves predictably rail <-> content;
  focus ring is obvious from 3 metres; Back returns along the actual path and
  restores focus by identity after detail/playback, lazy-shelf recomposition
  and process recreation. Keep the existing lazy shelves and focus-restoration
  logic.
- **Hero and shelves.** Home opens with a backdrop hero (title, concise
  metadata, progress, Play/Resume, Details) above large 16:9 shelves with
  clear shelf titles. Copy does not sit under tiny cards; shelves remain
  lazy/bounded. TV uses a 10-foot semantic type/spacing tier in `core:design`
  (no raw sp/dp values in TV screens).
- **TV entry.** TV first-run is sign-in and connection recovery only. Use the
  native system TV IME/on-screen keyboard, clear field labels, D-pad focus
  order, visible error focus, safe overscan margins and readable 10-foot
  targets. Do not add the mobile welcome tour to TV in this initiative.
- **TV playback stays TV.** Preserve full-screen TV playback, auto-hiding
  controls, media keys, accessibility timeout extension and Back behavior.
  Only align its typography and focus styling to the 10-foot tier.

## Delivery slices

Ship in order. Do not start the next slice until the previous slice passes its
visual, accessibility, compatibility and performance review. Keep each change
additive and reversible.

### Slice 1: first-run entry and connection recovery

Scope: phone/tablet sign-in and welcome tour presentation; TV sign-in entry;
shared connection-recovery components and strings; no shell or Home rewrite.

- Phone/tablet sign-in: measured adaptive brand/form composition with original
  Port Light horizon artwork, bounded form, semantic fields, inline errors,
  autofill/keyboard types, autocorrect off for server/username, IME
  Next/Next/Done, focus return to the invalid field, password never persisted
  or logged, cleartext warning preserved, last server address restored.
- Useful connection recovery: use existing `MarinerError` categories and
  localized messages to give one plain sentence and one next step
  (offline, cannot connect, timeout, TLS, invalid address, bad credentials,
  session expired, storage failure). Recovery uses the existing login/restore
  flow only: keep server/username, keep the form editable, offer retry and
  focus the server field when the address is the problem. Do not invent a
  health/probe endpoint or log tokens, addresses or passwords.
- Native keyboard/IME: keep edge-to-edge `imePadding`, scroll fields above the
  keyboard, native suggestions/autofill where appropriate, no custom keyboard
  on Android.
- Welcome tour: adaptive composition, original artwork, clear step progress,
  Back/Skip/Next/Finish, save-failure retry, RTL arrow folding, same
  account-scoped `onboarding.tour_completed` preference and manual replay.
- TV entry: 10-foot split composition, native TV IME, server remember,
  D-pad order, remote Back and retry/error focus. No phone layout reuse.
- Cut: the unbounded full-width phone form, numbered-circle tour card and
  generic error-only banner.

### Slice 2: native shell and artwork-led Home

Scope: phone bottom navigation + tablet rail, per-destination back stacks and
retained state; new Library hub using existing `/home` libraries data; Home
hero/shelves/libraries/empty/error states; TV rail + hero + shelves.

- Implement the five primary destinations and state retention, including
  selected-destination restore, Back semantics, re-select-to-root, and
  clearing on sign-out/account switch. Keep existing sign-in restore,
  session notices and destination creation extras working.
- Move discovery entries to the Library hub; remove the More sheet.
- Build the Home spotlight and artwork-led shelves from existing `/home`
  fields; keep Watch together spotlight/invite, refresh, maintenance and
  error/Downloads recovery. Home and Library may share one in-memory `/home`
  load, fenced by account, to avoid duplicate cold-start requests.
- Apply measured adaptive layout, existing theme roles and shared semantic
  typography. Add reduced-motion handling to new transitions/focus scaling and
  TV focus scale.
- TV: replace the Home top bar with the remote rail; build the 10-foot hero
  and shelves; keep focus restoration and lazy behavior.
- Cut: the Home-only stack, More sheet, text-only library chips, stretched
  tablet layout and TV top-bar navigation.

### Slice 3: search, library, detail, player and secondary destinations

Scope: Search as a primary destination; Library hub and all discovery
destinations; Detail/Show/Season; phone/tablet full-bleed player; Account and
Preferences; secondary routes and sheets.

- Search: debounced native search field with existing `/search` API, retained
  query/scope/results/scroll, accessible result announcements, suggestions,
  retry and paging; no new filter API.
- Library hub and secondary destinations receive the adaptive, artwork-led
  treatment while keeping their existing behavior, filters, pagination,
  actions and error/empty states.
- Detail: backdrop hero, poster/title/metadata/overview, primary Play plus
  responsive action grid; existing Download, Subtitles, Add to collection and
  Watch together flows continue, using sheets/routes suited to size.
- Player: full-bleed phone/tablet stage outside tab chrome with existing
  controls, subtitles, trickplay, markers, next-up, resume prompt and background
  behavior unchanged; TV playback keeps its remote-first model.
- Account/Preferences: keep all account, theme, language, privacy and sign-out
  behavior; present in the same visual system.
- Cut: equal-weight stacked detail buttons, bordered-box hero and top-bar
  player chrome on phone/tablet.

## Destination map

Every current Android destination is mapped. The Library hub is a new UI root
built from the existing `/home` libraries payload; it adds no server endpoint.

| Destination | Phone/tablet placement | Behavior |
|---|---|---|
| Home | Home tab root | Hero, shelves, libraries, Watch together, refresh/error states |
| Search | Search tab root | Retained query/results/scroll; item, show and person results |
| Library (hub) | Library tab root | Art-led library covers and entries to the discovery destinations below |
| Browse | Library tab stack | Existing library browse; Home library rail switches to Library and opens it |
| Favorites | Library tab stack | Existing favorites list/filters |
| Collections | Library tab stack | Existing collections list; creates and opens detail |
| CollectionDetail | Library tab stack | Pushed from Collections |
| AddToCollection | Active tab stack/modal | Opened from ItemDetail/ShowDetail as today |
| SmartPlaylists | Library tab stack | Existing smart playlist list |
| SmartPlaylistDetail | Library tab stack | Pushed from list |
| SmartPlaylistEditor | Library tab stack | Create/edit from list or detail |
| Genres | Library tab stack | Existing genres list |
| GenreDetail | Library tab stack | Pushed from Genres |
| People | Library tab stack | Existing people directory |
| PersonDetail | Library tab stack | Pushed from People/Search |
| Parties | Library tab stack | Existing party list; also reachable from Home/Detail actions |
| PartyLobby | Owning tab stack | Existing lobby flow; full-screen/sheet behavior preserved |
| PartyLive | Owning tab stack | Full-screen live party; existing controls preserved |
| Downloads | Downloads tab root | Existing offline list/actions, usable when Home fails |
| DownloadOptions | Active tab stack | Pushed from ItemDetail as today |
| ItemDetail | Active content tab stack | Opened from Home/Search/Library/Downloads |
| ShowDetail | Active content tab stack | Opened from Home/Search/Library |
| SeasonDetail | Active content tab stack | Pushed from ShowDetail |
| Playback | Full-screen over active tab stack | Hides tab bar/rail; Back returns to originating stack state; TV has its own full-screen route |
| SubtitleManagement | Active tab stack | Opened from ItemDetail/Playback as today |
| Account | Account tab root | Profile, devices, sessions, stats, tour replay, sign-out |
| Preferences | Account tab stack | Existing preferences/theme/language/playback controls |

TV map (only destinations that exist on TV today; phone-only destinations are
not added to TV in this initiative and need a separate 10-foot design):

| TV destination | Placement |
|---|---|
| Home | TV rail root: hero + shelves, retained scroll/focus |
| Search | TV rail root: native TV IME search + results |
| Browse | TV rail Library root: libraries then entries |
| Account | TV rail root: existing account/theme/sign-out |
| ItemDetail / ShowDetail / SeasonDetail | Pushed inside the active rail stack |
| Playback | Full-screen over the rail; existing controls/media keys preserved |

## Compatibility and contract guardrails

- No server API, DTO, error-code, manifest or OpenAPI change. Use existing
  endpoints and fields; `MediaItem.overview` and duration already exist in the
  checked-in DTOs. If a visual needs data the contract does not expose, omit
  it or raise it in the server repository first; never invent an endpoint.
- Preserve saved sessions, server address restore, encrypted session
  persistence, session-expiry notices, sign-out fences, account-scoped offline
  downloads, playback behavior, party behavior, locale/theme boot and cache,
  and the `onboarding.tour_completed` preference.
- Preserve existing saved navigation state additively: restore old saved
  stacks into the new owning stacks (or safely land on Home) instead of
  crashing or dropping the viewer.
- Follow existing ADRs without adding new ADRs or rules: separate mobile/TV
  shells, `core:design` tokens only, generated localization catalog, 48dp
  targets, semantic typography, RTL, no `utils`/`helpers`/`common`, no new
  third-party dependency. TV Material is already in the version catalog; use
  existing dependencies. Any new dependency is out of scope.
- Keep tests honest: update/add JVM and Robolectric tests per slice; no
  disabled, skipped or focused tests, and preserve existing public behavior.

## Visual and interaction acceptance (before approval)

Each slice needs all of the following before approval. The reviewer for
screenshots/video and performance must be independent of the implementer.

1. **Screen and locale matrix.** Capture compact phone portrait and landscape
   (at least 320x568dp and 411x891dp, plus 891x411dp), tablet portrait and
   landscape (at least 600x960dp and 960x600dp, including a half-width split),
   and TV 16:9 (960x540dp and a 1080p/4K-scaled viewport). Cover English,
   Arabic (RTL), German (long strings) and keep automated es/fr/pt parity
   checks. Cover font scale 100%, 150% and 200% (TV: 100% and 150%).
2. **States.** Fresh, loading, loaded with artwork, empty, offline/error,
   session expired, cleartext warning, keyboard open, focus traversal, and
   playback where in scope. Ensure no clipped labels, overlapping controls or
   unreachable actions.
3. **Real fixture artwork.** Visual acceptance uses real licensed or original
   artwork, not striped blocks, generated gradient cards or placeholder-only
   hero screenshots. Add approved fixture images to the test fixture server
   for poster, backdrop, headshot and avatar crops with license/attribution
   recorded in the fixture docs. Production behavior still falls back to Port
   Light for missing artwork, and the fallback path must have its own test
   screenshot.
4. **Typography and color.** Use `MarinerTypography`, `MarinerSpacing`,
   `MarinerRadius` and `MarinerPalette` semantic tokens only; no raw
   typography/colour/spacing literals in screens. Text over artwork sits on a
   readable scrim; essential copy wraps instead of truncating; contrast is
   verified with the existing theme contrast checks. TV uses the 10-foot
   semantic tier.
5. **Motion.** Respect system animator scale / Compose `MotionDurationScale`
   and use the existing `rememberReducedMotion` pattern. No autoplaying
   carousels, springs or attention loops. With motion off, focus is still
   clearly visible without scale animation; test scale 0 and 1.
6. **Accessibility.** TalkBack labels, roles, headings, live-region
   announcements, logical focus order, 48dp touch targets on phone/tablet and
   D-pad reachability/focus identity restoration on TV; status never conveyed
   by colour alone; TV overscan and 3-metre readability checked.
7. **RTL and bidi.** Arabic layouts mirror rail/tab/chevron directions, keep
   artwork unmirrored and keep mixed Latin/number metadata readable in logical
   order. Verify the same screen in LTR and RTL.
8. **Independent screenshot/video review.** The independent reviewer inspects
   captured screenshots across the matrix plus short videos for: first-run
   with IME and a failed connection recovery, phone tab switching/state
   retention and Back, and TV rail -> hero -> shelf -> detail -> Back focus.
   Attach artifacts to the slice review; unresolved visual diffs block
   approval. No new 1-10 rating is claimed.
9. **Independent performance review.** Record a before/after baseline on the
   same device/build/fixture server: cold start and session restore, sign-in
   connect, Home first content, shelf scroll/jank, tab switching, artwork
   load/decode concurrency and memory, and TV focus/scroll responsiveness.
   Confirm no main-thread disk/keystore/network work, bounded image work and
   no regression in frame timing, startup or memory. Report method, device,
   build, fixture revision and measured numbers; do not substitute a score for
   measurements.

## Immediate next step

Approve this brief, then implement Slice 1 only. Add the fixture-art assets
and the screenshot/video capture checklist alongside Slice 1 so the first
review starts with real evidence. Nothing in this document changes the server
contract or existing viewer sessions.
