<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/assets/logo.svg">
    <img src=".github/assets/logo-light.svg" width="96" alt="Port Light, the Mariner lighthouse">
  </picture>
</p>
<h1 align="center">Mariner for Android</h1>

<p align="center"><strong>Your media. Your server. Your rules, forever.</strong></p>
<p align="center"><a href="https://github.com/mariner-hq">Mariner</a> · <a href="https://github.com/mariner-hq/mariner-docs">Documentation</a> · <a href="https://github.com/mariner-hq/mariner/releases">Releases</a> · <a href="https://github.com/mariner-hq/mariner-docs/blob/main/docs/roadmap.md">Roadmap</a></p>

Native Mariner applications for Android phones, tablets, Android TV, Google TV and Fire TV.

Connect to your own Mariner server, browse your collection, pick up where you left off and take something with you when you're heading offline (offline downloads are mobile-only today).

## Availability

| Platform | Status |
|---|---|
| Android phone and tablet | In development |
| Android TV | In development |
| Google TV | In development |
| Fire TV | In development |

## Project status

On mobile, you can retry loading more titles after a failed library refresh.
Refreshing Favorites while removing a title keeps the removal in progress.
Favorites, collection contents, genre titles, smart playlist
results and person credits use the same poster rows as Browse. Titles wrap,
repeated metadata appears once, and removal actions are separate from opening
a title.

On mobile, switching from burned-in subtitles to Off or a text track rebuilds
the video stream at your current position so the old subtitles disappear.
Editing your profile keeps the active watch party visible on Home while
the app checks for updates.

If you sign back in while local download cleanup is pending, Downloads
and Download Options hide the previous session's copies until cleanup finishes.
Download Options checks for an existing local copy before enabling a new download.

If Search starts loading while you press the Search button, releasing it
dismisses the keyboard and keeps the existing request.

If you leave the app while a video is loading, playback stays paused
when you return. Press Play to continue.

Signing back into the same account prevents delayed playlist previews and
collection edits from affecting the new session. A new mobile sign-in
starts all five tabs fresh, even for the same account. Pending preferences and
welcome tour updates also stay with the original session. Restoring a saved session
also preserves profile edits made while validation is in progress.

On mobile, Preferences places reset buttons below controls at larger text
sizes. Each welcome tour step opens at the top, and both screens keep
content centered on tablets.
On short screens you can scroll to reach watch party controls and retry
actions. The live header adapts to larger text.
Smart playlists show long names in the scrolling page so the toolbar
stays compact. Editor actions stack at larger text sizes.
The collection picker scrolls as one page. Favorites gives large titles
a full row while keeping your grid preference.
People and Genres use more columns on wide screens and a single column
at large text sizes. Account dialogs scroll to keep actions reachable.

On TV, delayed errors from Search, Browse, Home, Account or playback cannot
sign you out of a new session. Restoring sign-in after choosing Change Server returns focus to the
server address without reopening the keyboard.
The TV Account screen keeps remote focus on your avatar or theme while
it saves. Use the horizontal arrows to move between choices in a row.
In TV Search, Down moves to the next row or Load more. At the bottom,
focus stays on the current result. Moving toward the navigation rail visits earlier results
first. Library returns focus to Retry when loading another page fails.

On phones and TV, clearing the server address during sign-in keeps it blank
even if the remembered address finishes loading later.

On TV, you can continue paging through a season or library after a refresh
interrupts loading the next page.

TV Search, Library and Account keep controls inside the TV overscan margins.
Home keeps the signed-in name clear of the rail while loading or showing an error.
Library cards pair each name and count with a movie, TV, music or library icon.
Search keeps Back, the query and Search on one row to leave more room
for results. Press Up from the query to reach Back. Submitting a search
closes the keyboard.

The Android mobile shell now includes Milestone 1 (sign in against your Mariner server with encrypted session persistence and a read-only Home feed), Milestone 2 (discovery read path: libraries, browsable library pages with paging, item/show/season detail, and search with people and title results), Milestone 3 (Media3 playback: direct and adaptive HLS playback, resume/progress sync, playlist readiness, fallback, player controls, background detach and explicit Play recovery, and cleanup), Milestone 4 (account-scoped offline downloads with WorkManager staging/atomic commits, Downloads management/options, local-only sign-out purge and offline local playback with persisted resume/progress), Milestone 5 player extras (subtitle selection/management with WebVTT overlay, subtitle search/preview/download/delete, chapters/markers and skip windows, trickplay seek previews, next-up card/navigation), Milestone 6 watch parties and live events (party discovery, lobby seats/ready/start, live shared-session playback sync, paced chat/reactions, shared burn-in subtitles, viewer-scoped live refresh hints and hardened SSE/lifecycle recovery), Milestone 7 discovery breadth (favorites, collections with membership pickers, smart playlists with rule editor and live preview, localized genres and people/person detail), Milestone 8 account and onboarding (profile editing, password change with safe wrong-password handling, watch stats, own devices and sessions management, first-run/manual welcome tour, storage notices and preferences-backed onboarding), and Milestone 9 preferences and preference-driven playback (registry-driven Preferences screen, runtime interface language with server-default locale boot, next-up autoplay countdown, finish navigation, resume prompt, default volume and subtitle defaults). Milestone 10 adds the Android TV, Google TV and Fire TV shell foundation: encrypted session restore/sign-out and typed notices, global dismissible signed-in notices, Home/Browse/Item/Show/Season/Search/Account navigation with remote focus and Back handling, lazy TV Home shelves and cards with keyed focus restoration/fallback and queued rapid D-pad moves, direct/adaptive HLS playback with background/foreground policy, progress sync, HLS validation/reanchor duration preservation, no-HDR SDR default and one-time direct-to-HLS fallback notice while active. Milestone 11 adds mobile discovery polish: shared Browse/Favorites/Person-credit filter, sort and grid/list query controls with active-filter chips, 422 recovery and account-fenced lookup loading/retry; People role/sort/direction controls; and Home watch party start invitations. Milestone 12 adds server theme runtime and remote artwork/avatar transport across mobile and TV: theme boot/catalog/selection, account-scoped cached snapshots, complete Material3 palette role mapping, localized built-in theme names, rating capability gating, scoped fetched artwork/headshots/season art/avatars with bounded EXIF-aware decode/cache/retry, lazy avatar pickers and typed image-serving contract endpoints. The shared core modules, Gradle convention plugins, Hilt, Room, DataStore, WorkManager, Media3, localization catalogues, OpenAPI contract manifest and verification gates are in place. Remaining mobile parity items are People grid view, the wider server filter operator matrix beyond the shared smart-playlist subset, Home invite music-library exclusion and UTC-day Featured spotlight rotation, original-file save/share and subtitle/HDR download options. TV subtitles/burn-in, markers/chapters, trickplay, next-up/autoplay/finish, resume prompt/restart/preferences/volume, account management beyond sign-out, offline downloads, favorites/collections/genres/people/smart playlists, parties, music/album UX and runtime interface language remain deferred on TV. Layout roles are parsed but not applied on Android; Collections overview and SmartPlaylist list rows have no poster paths; offline Downloads rows have no poster metadata; People grid remains unexposed.

Signed-in mobile destinations keep their own back stacks, view models and screen state when you switch tabs or Android recreates the screen, and reset on sign-out or account switch. Mobile solo HLS playback keeps your place, pauses when backgrounded and resumes from that position only when you tap Play; direct and offline playback stay ready without rebuilding.

In the mobile player, tap the video during playback to hide or reveal the controls. The timeline shows elapsed and total time at opposite ends. Jump back or forward ten seconds beside Play, or drag the timeline to preview available thumbnails and seek on release. The captions shortcut opens subtitle tracks directly when available. Settings also includes chapters and playback information.

On mobile, five persistent destinations are always available: Home, Search, Library, Downloads and Account. Compact widths use a floating inset tonal bottom capsule with deliberate horizontal and vertical breathing room, and tablets 600dp or wider use a matching inset persistent rail with the same destinations. Each destination uses a true capsule selection highlight in the elevated highest surface tone for clear tonal separation, optically balanced custom glyphs with a slightly heavier selected weight and a restrained tonal selection transition that snaps when system animations are off, while selected, unselected and selected-title foregrounds stay contrast-safe across production light/dark and custom themes. Compact bottom bar items keep full labels when every localized label fits the capsule slot with safe padding; otherwise, including narrow 360dp phones, large text and long translations, they stay icon-only with full semantic labels, long-press tooltips that clear the measured selected destination row and a centered visible selected destination name above the capsule, without clipping or reducing 48dp targets, and the rail sizes itself from measured labels. Each tab keeps its own back stack, search query, filters and scroll position; reselecting the active destination returns to its root or scrolls to the top, and Back pops the active stack then returns to Home.

Search is a primary destination with a debounced native field, clear-query control, all/movies/TV shows/people scope chips (transitioning to an accessible scope menu at large text), server suggestions shown when present and useful tab-empty, people-only and filtered-empty states that reuse existing query and scope data without search history persistence or new endpoints. Results are an adaptive lazy artwork grid with kind labels, wrapped metadata, Port Light fallback and a distinct people section; phone portrait uses two columns, tablets use measured multi-column grids and accessibility text uses one full-width horizontal card per result with bounded artwork. Search keeps editing focus and selection while typing or after blank input; a valid submission from the Search button or keyboard search action dismisses the keyboard so loading and results appear without another Back, retains the query and scope for immediate edits and ignores duplicate submits while loading, cancels stale debounced and in-flight responses, keeps typed queries debounced for 300ms, announces settled result counts and states through live regions, and preserves query, scope, results and scroll across Back and tab switches. Full-shell preview evidence for phone, compact landscape with insets and IME, tablet, long names, missing art, Arabic RTL at 200 percent text, empty, error and populated states is rendered to `app-mobile/build/outputs/search-previews`.

The Library hub leads with an adaptive artwork-first grid of your server's libraries using the existing Home cover artwork and Port Light fallback for missing art, with readable wrapped names and localized type and count metadata over a text-height-aware scrim that keeps every line legible on bright artwork; phones use one readable column, tablets use two or three columns from measured width, and large text scales the column minimum so wide tablets keep multiple columns while compact phones stay readable and metadata stays in view. Below the libraries, Favorites, Collections, Smart playlists, Genres, People and Watch parties appear as simplified icon-and-label Discover tiles that keep the existing destinations, callbacks and accessible action labels. Refresh stays visible and disabled while loading or refreshing, refresh progress and inline refresh errors that retry in place stay visible below the masthead at the top or while scrolled without moving grid content or covering covers, and loading, error and empty states keep Discover reachable; only visible covers load lazily through the scoped artwork loader. Full-shell preview evidence for phone, compact landscape with insets, wide tablet, Arabic RTL at 200 percent text, missing art, long names, bright white long names and sparse or empty states is rendered to `app-mobile/build/outputs/library-previews`.

Downloads presents your offline library as compact, unboxed rows led by a small refined Port Light tile (offline rows carry no poster metadata, so no remote artwork is requested), with a bold title, concise quality, size and meaningful-expiry summary, one purposeful status indicator, essential waiting and failure information, slim determinate or indeterminate progress with an accessible description and concise localized percentage, and quiet icon-and-label actions: contrast-safe Port Light Play, tonal cancel or retry, and a localized Details toggle, with accent status, progress, busy, selected and retry indicators resolved against every semantic surface for production and low-contrast custom themes. Details expands a polished panel with the complete localized metadata list, including subtitle track, HDR, delivered dynamic range, size, progress, expiry and device, plus a quiet delete action that still requires confirmation; delete is not repeated on every row. Phones use one readable column, wide tablets use two open columns with the persistent rail, compact landscape tightens the row so the first download and its actions stay reachable inside safe insets, and large text wraps titles and actions without clipping or RTL overflow. Loading, empty, error and pending deletion states use an unboxed Port Light horizon composition with a compact retry pill, busy and error notices announce updates through live regions, and list reconciliation, account isolation, race protections, polling and offline playback are unchanged. Full-shell preview evidence for populated, mixed progress, details, empty, error, pending deletion, phone, compact landscape with insets, wide tablet and Arabic RTL at 200 percent text is rendered to `app-mobile/build/outputs/downloads-previews`.

Opening a library from the hub or Home opens the browse destination on an adaptive lazy poster grid with one unified adaptive header: back, title, muted type and live item or show count, trailing refresh, filter and sort icon actions with active badges and indicators, a compact segmented grid/list selector and a horizontally scrolling removable active-filter rail. Wide and landscape headers keep one row so 640x360 keeps the first result title and selectable artwork above the navigation inset beside the rail, while narrow and large-text layouts stack the same action group below the title without scattering controls. Poster cards use restrained hairline art edges with captions directly on the canvas, scoped remote artwork with Port Light fallback for missing art, dense three-column phone tiles, measured multi-column tablets, one full-width accessible card per entry at accessibility text sizes and compact canvas-captioned list rows, with a compact text Load more action. Filters, sorting, paging, empty, error and retry states (including transient refresh and paging failures whose message and 48dp retry stay visible without manual scrolling in grid and list), browse-to-detail navigation, exact Back and tab restoration and retained scroll all stay intact without a new server endpoint; full-shell preview evidence for 360dp and 411dp phone, compact landscape with insets, tablet portrait and landscape, list mode, active filters, scrolled, long titles, missing art and Arabic RTL at 200 percent text is rendered to `app-mobile/build/outputs/browse-previews` using local-only photo fixtures when present.

Home keeps a visible Refresh action (disabled while loading or already refreshing), and a Home load error also offers Try again and a direct Downloads action. Loaded Home leads with an artwork-first spotlight hero chosen from the existing feed: playable Continue watching with progress, else playable Up next, else eligible Featured. The hero shows a legible localized backdrop scrim, title, compact metadata, overview when not resuming, progress and remaining time when available, and clear Resume or Play and Details actions using the existing playback and detail routes, with contrast-safe semantic foregrounds over the resolved Port Light brand surface so Resume, Play, Details and party actions stay legible across system and custom themes, large text and RTL. The ambient stage tint is sampled from the same shared decoded artwork as the visible backdrop so both share one fetch and decode, and the tint clears on artwork path or account namespace change while replacement art loads; the stage photograph bleeds behind the status bar where the shell is edge-to-edge while masthead controls stay inside the safe inset, a theme-aware top scrim matches status icon polarity at the hero and over scrolled content, and the photo feathers smoothly into diffuse art-derived color. The expanded heavy spotlight title, tighter Apple-like section rhythm, 20dp phone gutters and deliberate rail spacing follow the Apple Home composition. Continue Watching and Up next rails use fixed 212dp 16:9 cards with adjacent content visible on phones and tablets, metadata including real rounded-up remaining time, and a discreet 48dp Play or Resume affordance only when the item is genuinely playable and independently actionable; custom hero, card and refresh progress mirrors in RTL, including right-to-left fill and refresh travel. The promoted card is removed from its rail so its artwork loads once. Remaining media sections appear in order Continue watching, Featured (More to discover when a Featured card is promoted), Up next, Favorites and Recently added, followed by art-led library covers; any Watch together spotlight or invitation and the Libraries row keep their existing placement. Tablets use a bounded hero reading column over a full-width backdrop and wider poster and library shelves, compact landscape tightens hero spacing and fits the active stage to the available height so full Resume or Play and Details actions stay inside the first viewport with system insets while keeping cinematic art, and RTL with large text wraps and stacks hero actions while shelves remain reachable by natural scroll. A libraries-only feed keeps its clickable covers, refresh and maintenance notices while showing localized Home-specific highlights guidance that never calls populated libraries empty, and an empty media feed with an active watch party keeps both the party card and guidance visible without claiming there is nothing to watch; a truly empty server keeps its no-libraries guidance. Full-screen playback and live parties hide the navigation bar or rail and return to the stack you came from. Long spotlight titles adapt typography and stage height so a full long title and complete 48dp actions remain in the first viewport on compact phones while preserving accessible scroll, and full-shell preview evidence for compact, tall and tablet phones and tablets, Arabic RTL at 200 percent text, compact Search and tall Account full-shell selections, missing art, libraries-only and active-party states, production server dark/light contrast-safe actions, adaptive selected-title tooltips, and long-title heroes with remaining time is rendered to `app-mobile/build/outputs/home-previews`.

Mobile item detail opens straight onto a full-bleed backdrop with a generous art window and scrim behind the poster, title, compact metadata, overview and actions, with a prominent Play button and quiet icon-led Download, Subtitles, Favorite, Add to collection and Watch together tiles. The loaded screen drops the generic top bar: an inset-safe scrimmed Back control sits over the artwork and a compact title bar appears only after scrolling. The backdrop is measured against the viewport so the title, Play and overview stay in the first viewport on phones, wide tablets and compact landscape; wide landscape layouts pose identity and a narrower actions column side by side, action rows balance their last row instead of stranding Start party, tablets keep a bounded reading column, large text stacks full-width full-label action rows, and RTL mirrors controls without mirroring artwork. Missing artwork falls back to Port Light, backdrop and poster artwork each load once, and every existing error, busy and retry state is preserved. Preview evidence with the full shell, tabs, insets, RTL at 200 percent text and tablet landscape is rendered to `app-mobile/build/outputs/item-detail-previews`.

Mobile show and season detail use the same artwork-first stage, inset-safe Back overlay, compact scroll title and adaptive layout. Show detail leads with the series poster, title, year, rating, average runtime and overview, keeps Add to collection as its primary action, and presents seasons as poster-led cards with overview text and one- or two-column placement from measured space. Season detail shows the parent show as an eyebrow, season number, year and episode count as metadata, and paginated episode rows with 16:9 artwork, episode number, year and overview; season cards and episode rows follow the hero directly so selection stays visible in the first viewport where space allows, short landscape at standard text keeps the first season card or episode row with a 48dp target inside the safe initial viewport, selecting a season or episode follows the existing routes, and no separate playback action is added where the server contract has none. Missing artwork falls back to Port Light, large text and RTL stack content naturally, and preview evidence is rendered to `app-mobile/build/outputs/show-detail-previews` and `app-mobile/build/outputs/season-detail-previews`.

On TV, a persistent compact start rail offers Home, Search, Library and Account. It stays icon-first and unboxed while you browse content, then overlays a scrim and every destination label together with a single Port Light focus ring when the rail is focused, without shifting content. The selected destination keeps a quieter filled tint and slim marker, and the brand and icon column stay anchored during expansion. Each rail destination keeps its own back stack, query and screen state, reselecting returns to its root, Back returns along the path and then to Home, and your place and focus are restored after detail, playback, tab switches and Android recreation. On TV Search, the D-pad keeps moving the text cursor while editing and returns to the selected rail from an empty query or cursor edge with RTL mirroring, while Back dismisses the on-screen keyboard first and keeps the query and results. The rail mirrors for RTL, reserves a responsive 5% overscan safe frame around its brand, markers, icons and labels without shifting content, supports large text, snaps without scaling when system animations are off, and hides during full-screen playback.

TV Home opens with a cinematic backdrop hero chosen from the existing feed: playable Continue watching with progress, else playable Up next, else an eligible Featured show or playable movie. A legible dark scrim keeps the source label, full wrapping title, concise metadata, progress and remaining time, Resume or Play, and Details readable from across the room even over bright wave artwork; the primary hero action uses the resolved Port Light action pair and the secondary hero action resolves readable content over its scrim, and every hero action draws one high-contrast two-band focus ring (a light ring over a dark separating inset on dark themes, the opposite on light themes) inside the existing edge band with no geometry change, while one quiet closely fitted round backdrop behind the loading label and Refresh keeps the single Port Light focus ring at 3:1 or better and the loading text at 4.5:1 or better against its adjacent surface without changing action geometry or stacking extra frames. The promoted card leaves its shelf so its artwork loads once, the first shelf stays visible beside the first 10-foot layout, and measured shelf placement keeps lower shelf headings whole inside the 5% safe frame or below the fold at rest after refresh failure or a long hero title without removing scrollable content. Progress cards prioritize a complete localized watched percentage when width is constrained, keep the full year and percentage in accessibility metadata without shrinking type, and use measured large-text shelf spacing without a dead gap or unsafe focus landing. Partially visible shelf cards keep their natural decorative artwork peeks while their interactive and accessibility bounds stay clipped to the visible art inside the horizontal safe viewport, so peeking targets never cross the safe edge in RTL or LTR and focused cards still land and activate safely. Hero and shelf actions use the existing playback, item and show routes, keep deterministic D-pad movement through hero, shelves and Refresh, restore focus by identity after detail, playback, rail return and recreation, keep refresh focus, ring and steady geometry through repeated remote Center, loading announcements, success and failure in both hero and no-hero layouts without stealing deliberate rail or content movement, never let late Home data steal deliberate rail focus, keep the focus ring without scaling when motion is off, and fall back to Port Light for missing artwork. TV Home previews are rendered to `app-tv/build/outputs/tv-home-previews`.

TV movie, episode, show and season detail use one cinematic, remote-first detail frame: a full-bleed backdrop with a directional feather that protects the start-side copy while leaving the opposite focal art vivid, and a quiet directional Back arrow inside the 5% overscan safe frame. A poster card anchors beside one cohesive start-aligned copy column carrying the bold title, concise metadata with genres, an unlabelled short synopsis and the contrast-safe resolved Port Light icon-led Play pill with breathing room on item detail; disabled Play, secondary load-more and retry actions resolve readable content over their scrim, and focused actions draw the same high-contrast two-band ring with a separating inset across production and low-contrast custom themes without changing action geometry. Genres and hero metadata are not repeated in the lower Details rows, and when the hero synopsis overflows an Overview section keeps the full synopsis reachable below; item, show and season cast and crew headings stay grouped with their first credit either whole inside the safe frame or entirely below the fold at rest instead of clipping at the bottom edge. Show detail puts the first season immediately below the hero and season detail keeps the first episode and paged episode browsing directly below the hero. Seasons, episode rows, metadata rows and cast/crew rows stay lazy so only visible artwork, including headshots, is requested, with a Port Light placeholder in the bounded poster card when artwork is missing. Focus starts on Play, the first season or the first episode, returns to Back on missing items, empty lists, loading and errors, stays inside the safe crop in LTR and RTL at 150% text, traverses off-screen seasons and episodes with deterministic D-pad moves, enters the non-activating reading area to page lower metadata and credits on item, show and season detail, restores the last focused row across Back, nested detail returns and rail return, including exact scroll and bounds where laid out, async loading, offscreen targets and deterministic missing-target fallback, and exposes one clear focus ring without idle outlines or boxed rows, with paired focused and unfocused full-shell proof images rendered to `app-tv/build/outputs/action-contrast-previews/full-shell`. Custom-named seasons keep their localized season number in season rows and hero metadata, while localized default and blank season names avoid duplicate labels and missing years or specials stay legible. All existing actions and contract fields are preserved without inventing Play on show or season detail, and full-shell previews are rendered to `app-tv/build/outputs/tv-detail-previews`.

Home shelves and Library grids use aligned artwork-first cards with two-line ellipsized titles, readable metadata, full accessible names, progress on the artwork edge and a clear Port Light focus ring that does not resize or reflow cards.

On mobile sign-in, the Port Light horizon, brand, tagline and heading fold away while the keyboard is open so username, password and Connect stay above it on compact screens, while large text scrolls naturally. A warning shows the normalized effective address for remote plain-HTTP servers on both sign-in steps without echoing query strings or credentials.

On TV sign-in, the focused field, validation warning or error and Connect stay above the on-screen keyboard with comfortable space. When space is tight the server summary yields to them and returns when the keyboard closes, while the focused field stays fully visible and other actions remain scrollable across large text and RTL.

On mobile and TV, retrying playback keeps the new stream separate from cleanup of the previous attempt. On mobile, a watch party can reconnect without a delayed response stopping the restored stream. Starting another subtitle search dismisses the previous preview, even if it is still loading.

Cancelling a local download stops that transfer and removes its partial file without interrupting other downloads. If you retry, a late update from the previous transfer cannot overwrite the new copy.

To sign out on mobile, open Account > This device > Sign out and confirm. The prompt explains that signing out removes only the signed-out account's offline copies from this device while your library and downloads on the server stay intact. Cancel or Back leaves you signed in. Sign-out also works offline; if local cleanup is still pending, a maintenance notice indicates it. Saved server addresses and encrypted sessions restore across app upgrades.

TV Library keeps Refresh beside the title so more artwork fits on screen. Returning to the library grid restores focus to the library you opened, even if its position changed.

TV Account opens on Change avatar and returns there when you close the picker. The avatar grid keeps your current portrait and Close button visible while you browse. On wide screens, your name and avatar sit beside the server and profile details. Below Server default, you can move left and right between theme choices. Larger text stacks the profile details and theme choices in one column.

TV Search groups matching titles and people into separate rows. Move sideways to browse a row or down to switch rows. Select a title to open its details. People show names, photos and available credits and are read-only.

On TV, playback opens with Play or Pause focused between two ten-second jump buttons. Move up to seek on the timeline, with elapsed time and duration at opposite ends.

Controls hide after a few seconds of steady play. Press a direction, Center or Enter to show them again without activating the focused control, and use the media play/pause, rewind and fast-forward keys at any time. Back exits whether controls are shown or hidden, while the onscreen Close button is available only after controls are shown. Controls stay visible while paused, buffering, loading, ended, failed or scrubbing. Touch exploration keeps them visible indefinitely; otherwise system accessibility timeouts can extend how long they stay up. The direct-to-HLS fallback notice stays visible for a longer interval.

The shared server contract lives in the [Mariner repository](https://github.com/mariner-hq/mariner). User documentation lives in [mariner-docs](https://github.com/mariner-hq/mariner-docs).

## Development

### Quickstart

Only the Android SDK system image for the target you run is needed: `system-images;android-35;google_apis;x86_64` for `mobile`, or `system-images;android-36;android-tv;x86_64` for `tv` and `amazon`.

```sh
./scripts/dev.sh          # phone/tablet debug build in mariner-dev-phone
./scripts/dev.sh tv       # Google Play Android TV debug build in mariner-dev-tv
./scripts/dev.sh amazon   # Amazon debug build in mariner-dev-tv (Android TV emulator, not Fire OS)
./scripts/dev.sh --help
```

The first run creates the persistent dev AVDs with `avdmanager`; later runs reuse the running emulator for that target. `amazon` uses the Android TV emulator, not a Fire OS emulator. Each run builds local debug source with the Gradle wrapper, waits with bounded timeouts for boot and the package manager, installs with `adb -s <emulator> install -r` to preserve app data, launches the app and shows it on the desktop, then exits while leaving the emulator running. The script never wipes AVDs, uninstalls apps or downloads missing SDK packages; if a required image is absent it fails with the exact `sdkmanager` command to run. The script resolves the SDK from `sdk.dir` in `local.properties`, then `ANDROID_HOME`, then `ANDROID_SDK_ROOT`.

New and existing stopped dev AVDs get `hw.keyboard=yes`, `hw.keyboard.lid=no`, `hw.gpu.enabled=yes` and `hw.gpu.mode=auto`, preserving AVD data and unrelated settings. Set `MARINER_DEV_GPU_MODE=host` on Linux with a working host GPU, or `MARINER_DEV_GPU_MODE=software` to force SwiftShader. A running dev AVD is never edited: if it still has old keyboard or GPU settings, stop it and rerun the script.

On Linux Wayland, when scrcpy is available in `PATH` or `~/.local/bin`, a stopped dev AVD starts headless with the host GPU and `-feature -Vulkan`, and the launcher attaches scrcpy to that exact emulator serial using UHID keyboard input, `--no-clipboard-autosync`, `--hwdec=disabled` and a bounded preview size with private logs. If the preview was closed, rerunning reattaches it; an already attached or externally started serial-specific scrcpy preview is reused without duplicate windows, and a viewer startup failure fails the run clearly. Without scrcpy, or outside Linux Wayland, a stopped AVD starts with the visible emulator window. A running headless dev AVD without scrcpy fails with instructions to install scrcpy or stop the emulator for a visible restart.

#### Local troubleshooting

- Keyboard: focus the scrcpy preview or emulator window to type. Closing the preview and rerunning `./scripts/dev.sh` reattaches it. If an existing running dev AVD still has no hardware keyboard input, close it or stop it with `adb -s <serial> emu kill`, then rerun `./scripts/dev.sh` so the stopped AVD is repaired without wiping data.
- Server address: `https://media.example.com` is only the sign-in field placeholder, not a Mariner server. Enter your real server address. From an emulator, a server on the same host is at `10.0.2.2` (for example `http://10.0.2.2:<port>`), not `localhost`, which points at the emulator itself. A DNS lookup failure for a placeholder or misspelled host can be shown as an offline error, so verify the address and host connectivity before troubleshooting offline mode.

### Build and verify

Requirements: JDK 25, Android SDK with platform 37.2 and build-tools 37.0.0, and the committed Gradle wrapper.

```sh
./gradlew test
./gradlew :app-mobile:assembleDebug
./gradlew :app-tv:assemblePlaystoreDebug :app-tv:assembleAmazonDebug
bash scripts/verify.sh --all
```

[Architecture](docs/architecture.md) · [Testing](docs/testing.md) · [Release](docs/release.md) · [Decisions](.agents/decisions/README.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request. Security reports go through the private process in [SECURITY.md](SECURITY.md).

Available under your choice of the [MIT](LICENSE-MIT) or [Apache 2.0](LICENSE-APACHE) license. [Credits](NOTICE)

---

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/assets/logo.svg">
    <img src=".github/assets/logo-light.svg" width="40" alt="">
  </picture>
</p>
<p align="center"><strong>Built by one Mariner, for the rest of us.</strong></p>
<p align="center"><a href="https://github.com/mariner-hq#behind-the-lighthouse">Behind the Lighthouse</a> · <a href="https://github.com/mariner-hq/.github/blob/main/CONTRIBUTING.md">Contribute</a> · <a href="https://github.com/sponsors/mariner-hq">Support Mariner</a> · <a href="https://github.com/mariner-hq/.github/blob/main/SECURITY.md">Security</a></p>
