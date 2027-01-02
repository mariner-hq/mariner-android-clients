<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/assets/logo.svg">
    <img src=".github/assets/logo-light.svg" width="96" alt="Port Light, the Mariner lighthouse">
  </picture>
</p>
<h1 align="center">Mariner for Android</h1>

<p align="center"><strong>Your media. Your server. Your rules, forever.</strong></p>
<p align="center"><a href="https://github.com/mariner-hq">Mariner</a> · <a href="https://github.com/mariner-hq/mariner-docs">Documentation</a> · <a href="https://github.com/mariner-hq/mariner-android-clients/releases">Android releases</a> · <a href="https://github.com/mariner-hq/mariner-docs/blob/main/docs/roadmap.md">Roadmap</a></p>

Watch movies and shows from your own [Mariner server](https://github.com/mariner-hq/mariner) on Android phones, tablets, Android TV, Google TV and Fire TV.

Start a film on your TV, pick it up on your phone or save a few episodes for the trip home. Your server keeps track of where you left off.

![Mariner Home on a phone and TV, showing a film ready to resume and shelves of titles from a sample library](.github/assets/home.jpg)

## What's inside

- **Your library.** Browse by title, genre or cast. Open a show to explore its seasons and episodes. On phones and tablets, a movie without a separate backdrop uses its poster as the background on the detail page.
- **Cast and crew on phones and tablets.** Swipe through credits, show the full list and tap a linked name to explore that person's titles. Back returns you to the same spot.
- **Search on mobile.** Open Genres, People or Collections before typing. Press Back to retrace your steps without losing your place in Library.
- **Long lists.** More titles load as you scroll or move the TV focus toward the end. Use Load more when offered. Back restores your place.
- **Playback preferences.** On server 0.6.0, use mobile settings to choose your preferred audio language and when playback enters Continue Watching or counts as finished.
- **Watch history.** Mark a movie or episode as watched or reset its progress from its details on supported servers. Open details check for changes from other devices every 15 seconds while connected. Resetting progress keeps your lifetime play count.
- **Account access.** On server 0.6.0, use Account on your phone or tablet to review a TV code, approve or reject it, or sign out everywhere. Signing out everywhere also ends your current session.
- **Playback.** Stream directly or let the server adapt the video to your connection. Jump ten seconds in either direction and resume from your last position.
- **Mobile music queue.** In a music library, open the queue above the results and choose a track. It plays the available tracks loaded so far in listing order. Load more results before opening the queue to include them. Previous and Next keep a paused player paused. Back stops playback and returns to the library.
- **Mobile mini-player.** Tap the down arrow during solo playback to keep watching while browsing. Pause or resume above the tabs, tap the video or title to expand, or close the player. Back still closes full-screen playback. The mini-player stays inside the app and never starts the next episode automatically.
- **Picture-in-picture.** On supported phones and tablets running Android 8 or later, choose Picture-in-picture while a solo video is playing full screen to watch over other apps. Expand to return or dismiss the window to stop. Pressing Home alone does not start picture-in-picture.
- **Player settings.** Adjust speed, switch between playable audio tracks and limit resolution when multiple sizes are available. On TV and in mobile downloads, choose embedded captions when the player detects them. On TV, Back closes settings before leaving playback.
- **Episodes.** During solo streaming, open the episode list to switch seasons or choose another episode. Use Previous or Next when a neighboring episode is available.
- **Chapters and skips.** When the server supplies markers, use Chapters to jump to a scene or select Skip intro or Skip credits. On TV, press Up from the seek bar to reach these actions. With controls hidden, press Up to focus a visible skip prompt. Back closes the chapter list.
- **Activity.** Open Activity from Account on mobile to review recent events visible to your account.
- **Phone and tablet.** Download for offline viewing, organize collections, build smart playlists and watch together with synchronized playback, chat and reactions.
- **TV.** Browse with the remote and move sideways through a shelf. In details, press Down to reach cast and crew. Select a linked person to explore their titles, then press Back to return to the same credit and scroll position. You can also open people from Search.

## Getting started

1. [Set up Mariner](https://github.com/mariner-hq/mariner-docs/blob/main/docs/guide/quick-start.md) or ask the person hosting your library for the server address and an account.
2. Choose your device below. The Android apps are in release-candidate development. Until the first [Android release](https://github.com/mariner-hq/mariner-android-clients/releases) is published, [build from source](#quickstart).
3. Enter the server address, including `https://`, and sign in. Choose Done after typing your password, or press Enter on TV. Use HTTPS whenever possible. Plain HTTP sends credentials and media unencrypted.
4. On TV with server 0.6.0, you can also sign in by code. Scan the QR code or open the displayed address on your phone. Enter the separate code, check the account and approve only a TV you recognize.

On Android 17 or newer, choose **Allow local network access** for a server on
your home network, then allow **Nearby devices**. If Android stops asking,
enable Nearby devices in Mariner’s app permissions and retry. After an upgrade,
you can grant access while signed in or keep using downloads on mobile.

| Device | APK to choose | Development command |
|---|---|---|
| Android phone or tablet | `mobile` | `./scripts/dev.sh` |
| Android TV or Google TV | `tv-playstore` | `./scripts/dev.sh tv` |
| Fire TV | `tv-amazon` | `./scripts/dev.sh amazon` |

The apps require Android 7.0 (API 24) or newer. Both TV builds share an application ID. Install the one for your device.

**Watching offline?** On a phone or tablet, choose a prepared copy for compatibility or select Original when offered. Original files can be larger and may use formats your device can’t play. Both stay inside Mariner. Remove the existing copy before switching formats.

Wait until the copy is ready in Downloads. If Home can’t reach the server, you can resume unfinished downloads from Continue Watching. On servers that support playback sync, the app sends saved progress when you reconnect. Older servers keep offline progress on this device. Signing out removes this account’s local copies and leaves the server library intact.

## Build from source

### Quickstart

Install JDK 25 and the Android SDK with platform 37.2, build tools 37.0.0, command-line tools, platform tools and the emulator. Set `ANDROID_HOME` to your SDK directory.

```sh
git clone https://github.com/mariner-hq/mariner-android-clients.git
cd mariner-android-clients
./scripts/dev.sh
```

The launcher builds the current checkout, creates or reuses a development emulator, installs the app while preserving its data and opens it. If an SDK image is missing, it prints the exact installation command. Both TV variants use the Android TV emulator. Fire OS testing requires a Fire TV device.

From the emulator, use `10.0.2.2` to reach a server running on your computer. For example, `http://10.0.2.2:7797` reaches Mariner on its default port. Inside the emulator, `localhost` refers to the emulator itself.

```sh
./scripts/dev.sh --help          # Emulator and preview options
bash scripts/verify.sh --all     # Run the same checks as CI
```

## Under the hood

The apps use Kotlin, Jetpack Compose and Media3. The mobile and TV interfaces share networking, encrypted session storage, playback and design components. Mobile downloads use Room and WorkManager.

[Architecture](docs/architecture.md) · [Decisions](.agents/decisions/README.md) · [Testing](docs/testing.md) · [Release guide](docs/release.md) · [Server API](https://github.com/mariner-hq/mariner/blob/main/openapi/spec.json)

Release maintainers: follow [first enrollment](docs/release.md#first-enrollment-for-an-individual)
before running `./scripts/release/setup.sh`. Building from source needs no release keys.

## Contributing

Bug reports, translations and playback compatibility reports are welcome. Include the device model, Android or Fire OS version, app version and server version. Remove server addresses and credentials from logs and screenshots.

[Contributing](CONTRIBUTING.md) · [Code of conduct](CODE_OF_CONDUCT.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md)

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
