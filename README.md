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

The Android mobile shell now includes Milestone 1 (sign in against your Mariner server with encrypted session persistence and a read-only Home feed), Milestone 2 (discovery read path: libraries, browsable library pages with paging, item/show/season detail, and search with people and title results), Milestone 3 (Media3 playback: direct and adaptive HLS playback, resume/progress sync, playlist readiness, fallback, player controls, background detach and explicit Play recovery, and cleanup), Milestone 4 (account-scoped offline downloads with WorkManager staging/atomic commits, Downloads management/options, local-only sign-out purge and offline local playback with persisted resume/progress), Milestone 5 player extras (subtitle selection/management with WebVTT overlay, subtitle search/preview/download/delete, chapters/markers and skip windows, trickplay seek previews, next-up card/navigation), Milestone 6 watch parties and live events (party discovery, lobby seats/ready/start, live shared-session playback sync, paced chat/reactions, shared burn-in subtitles, viewer-scoped live refresh hints and hardened SSE/lifecycle recovery), Milestone 7 discovery breadth (favorites, collections with membership pickers, smart playlists with rule editor and live preview, localized genres and people/person detail), Milestone 8 account and onboarding (profile editing, password change with safe wrong-password handling, watch stats, own devices and sessions management, first-run/manual welcome tour, storage notices and preferences-backed onboarding), and Milestone 9 preferences and preference-driven playback (registry-driven Preferences screen, runtime interface language with server-default locale boot, next-up autoplay countdown, finish navigation, resume prompt, default volume and subtitle defaults). Milestone 10 adds the Android TV, Google TV and Fire TV shell foundation: encrypted session restore/sign-out and typed notices, global dismissible signed-in notices, Home/Browse/Item/Show/Season/Search/Account navigation with remote focus and Back handling, lazy TV Home shelves and cards with keyed focus restoration/fallback and queued rapid D-pad moves, direct/adaptive HLS playback with background/foreground policy, progress sync, HLS validation/reanchor duration preservation, no-HDR SDR default and one-time direct-to-HLS fallback notice while active. Milestone 11 adds mobile discovery polish: shared Browse/Favorites/Person-credit filter, sort and grid/list query controls with active-filter chips, 422 recovery and account-fenced lookup loading/retry; People role/sort/direction controls; and Home watch party start invitations. Milestone 12 adds server theme runtime and remote artwork/avatar transport across mobile and TV: theme boot/catalog/selection, account-scoped cached snapshots, complete Material3 palette role mapping, localized built-in theme names, rating capability gating, scoped fetched artwork/headshots/season art/avatars with bounded EXIF-aware decode/cache/retry, lazy avatar pickers and typed image-serving contract endpoints. The shared core modules, Gradle convention plugins, Hilt, Room, DataStore, WorkManager, Media3, localization catalogues, OpenAPI contract manifest and verification gates are in place. Remaining mobile parity items are People grid view, the wider server filter operator matrix beyond the shared smart-playlist subset, Home invite music-library exclusion and UTC-day Featured spotlight rotation, original-file save/share and subtitle/HDR download options. TV subtitles/burn-in, markers/chapters, trickplay, next-up/autoplay/finish, resume prompt/restart/preferences/volume, account management beyond sign-out, offline downloads, favorites/collections/genres/people/smart playlists, parties, music/album UX and runtime interface language remain deferred on TV. Layout roles are parsed but not applied on Android; Collections overview and SmartPlaylist list rows have no poster paths; offline Downloads rows have no poster metadata; People grid remains unexposed.

Signed-in Home and destination screens keep their place when Android recreates the screen and reset on Back, sign-out or account switch. Mobile solo HLS playback keeps your place, pauses when backgrounded and resumes from that position only when you tap Play; direct and offline playback stay ready without rebuilding.

On mobile, Home keeps Search and Account in the top bar and puts secondary destinations under More: Offline > Downloads, Discover > Favorites, Collections, Smart playlists, Genres and People, and Actions > Watch together and Refresh. Search and Account stay available while Home loads or fails, and a Home load error also offers Try again and a direct Downloads action. Refresh is disabled while Home is loading or already refreshing. Media sections appear in order Continue watching, Featured, Up next, Favorites and Recently added when present. The first available media section leads, followed by any Watch together spotlight or invitation and the Libraries row, then the remaining sections (when Recently added leads, its first library row comes before those two rows and the rest follow). Compact phones keep the full leading media card, the next section and More actions reachable by scrolling.

On mobile sign-in, the Port Light horizon, brand, tagline and heading fold away while the keyboard is open so username, password and Connect stay above it on compact screens, while large text scrolls naturally. A warning shows the normalized effective address for remote plain-HTTP servers on both sign-in steps without echoing query strings or credentials.

On TV sign-in, the focused field, validation warning or error and Connect stay above the on-screen keyboard with comfortable space. When space is tight the server summary yields to them and returns when the keyboard closes, while the focused field stays fully visible and other actions remain scrollable across large text and RTL.

To sign out on mobile, open Account > This device > Sign out and confirm. The prompt explains that signing out removes only the signed-out account's offline copies from this device while your library and downloads on the server stay intact. Cancel or Back leaves you signed in. Sign-out also works offline; if local cleanup is still pending, a maintenance notice indicates it. Saved server addresses and encrypted sessions restore across app upgrades.

On TV, playback controls hide after a few seconds of steady play. Press a direction, Center or Enter to show them again without activating the focused control, and use the media play/pause, rewind and fast-forward keys at any time. Back exits whether controls are shown or hidden, while the onscreen Close button is available only after controls are shown. Controls stay visible while paused, buffering, loading, ended, failed or scrubbing. Touch exploration keeps them visible indefinitely; otherwise system accessibility timeouts can extend how long they stay up. The direct-to-HLS fallback notice stays visible for a longer interval.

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
