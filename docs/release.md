# Release and distribution

## Release from main

Ordinary pushes to `main` run **Verify**. They never tag or publish a build.
The [Release Android workflow](https://github.com/mariner-hq/mariner-android-clients/actions/workflows/release.yml)
publishes three installable APKs, `SHA256SUMS`, `SIGNING-CERTIFICATE.txt`
and a CycloneDX 1.6 `SBOM.cdx.json` covering the three resolved Gradle runtime
graphs. The inventory excludes build tools and does not audit embedded code.
Signed Play bundles are delivered separately for Console upload.

1. In `gradle.properties`, set `mariner.versionName` (without `v`) and
   increase `mariner.versionCode` above every previous upload for both app
   IDs. Update `CHANGELOG.md` and merge the reviewed source into `main`.
2. Select **Actions > Release Android > Run workflow** on `main`. Enter
   the matching tag, for example `v1.0.0-rc.1`. Leave **publish** unchecked
   to run all verification gates and rehearse signing with a disposable
   key. This creates no tag or GitHub Release.
3. Complete the [release checklist](#release-checklist) and device review.
   Run again with **publish** checked to sign and publish that version.
   A new `vX.Y.Z` or `vX.Y.Z-rc.N` tag pushed at the current `main` tip
   also requests publication. Use one trigger per version.

The equivalent manual commands are:

```sh
gh workflow run release.yml --ref main -f tag=v1.0.0-rc.1 -f publish=false
# After provisioning: approve signing, discard signed files, no publication.
gh workflow run release.yml --ref main -f tag=v1.0.0-rc.1 -f production_rehearsal=true
# Only after sign-off:
gh workflow run release.yml --ref main -f tag=v1.0.0-rc.1 -f publish=true
```

The workflow checks the `main` SHA before verification and before publishing.
It stages unsigned APKs, unsigned bundles and the inventory for one day.
Treat these Actions artifacts as public. A separate approved job signs
the builds and checks both certificates. For publication it retains the
signed APKs for seven days and encrypted Play uploads for 30 days. Only
the final job can write repository contents. It checks hashes, creates
the tag on manual publication, verifies the tag target, uploads all assets
to a draft and then publishes it. RCs are prereleases and never become
Latest. If `main` moves, start a new run for the reviewed tip. If a tag or
draft already exists, inspect its exact commit and assets before recovery.
Never move a published tag or overwrite its downloads.

## First enrollment for an individual

Run `./scripts/release/setup.sh` on a trusted local machine with JDK 25,
OpenSSL 3, Python 3 and authenticated GitHub CLI access. Mount two separate
encrypted backup drives. Store three distinct random printable ASCII passwords
(at least 32 characters each) in a password manager. The script creates or
checks `~/.local/share/mariner-android-signing`, verifies both copies byte
for byte and requests confirmation before provisioning GitHub. Verify that
the backup paths really are on separate media. Retain the fingerprints
independently. To recover, restore the complete directory and passwords;
never generate replacement keys to work around a failed restore.

1. Register a [personal Play account](https://play.google.com/console/signup),
   complete identity and device verification and create separate listings
   for `blue.mariner.mariner` and `blue.mariner.mariner.tv`. Domain ownership
   alone does not register either ID. Check both package and signer registrations
   under [Android developer verification](https://developer.android.com/developer-verification/guides/google-play-console).
2. During [Play App Signing](https://developer.android.com/studio/publish/app-signing)
   enrollment use Play's encrypted import instructions for `distribution.p12`
   (alias `distribution`) for both packages. Register `upload.pem` as the
   separate upload certificate. Compare both fingerprints in each listing
   before submitting. Opt the TV listing into Android TV review.
3. Use closed testing for both listings. New personal accounts require
   [12 continuously opted-in testers for 14 days](https://support.google.com/googleplay/android-developer/answer/14151465)
   before applying for production access. Approval is separate.
4. Register at the [Amazon console](https://developer.amazon.com/apps-and-games/console),
   verify identity and submit the Amazon APK for Fire OS TV devices. Check
   target SDK acceptance with Amazon and test through Live App Testing.
   [Amazon re-signs APKs](https://developer.amazon.com/docs/app-submission/understanding-submission).
   Record the delivered fingerprint. The shared TV package cannot update in
   place across different signers. Test same-channel upgrades. Vega OS needs
   a different application format.
5. For each store, provide screenshots, TV art as applicable, privacy policy,
   audience, rating, disclosures, markets, and a working HTTPS demo server
   with reviewer instructions. First submissions and review remain manual.
   Never use personal account passwords as reviewer credentials.

### Retrieve a tagged delivery

Use the successful publish run ID and matching tag. Verify GitHub provenance
before decrypting: anyone with the public recipient certificate can seal a file.
Retain an offline copy before the Actions retention period expires.

```sh
tag=v1.0.0-rc.1
repo=mariner-hq/mariner-android-clients
keys="$HOME/.local/share/mariner-android-signing"
gh run download "$RUN_ID" -R "$repo" -n encrypted-play-uploads
gh attestation verify "play-$tag.cms" -R "$repo" --source-ref "refs/tags/$tag" # tag push
python3 -B scripts/release/store_archive.py open "$tag" "play-$tag.cms" \
  "$keys/archive.pem" "$keys/archive.key" "$HOME/play-$tag"
(cd "$HOME/play-$tag" && sha256sum --strict -c SHA256SUMS)
```

For manual dispatch use `--source-ref refs/heads/main` instead. Check the
attested commit against the release tag. Compare `keytool -printcert -jarfile`
on each AAB with the saved upload fingerprint. Submit the mobile and Play TV
AABs to their respective listings, and the GitHub Amazon APK to Amazon.

## Store targets

- Google Play: `app-mobile` and `app-tv` `playstore` flavor.
- Amazon Appstore: `app-tv` `amazon` flavor for Fire TV.

On a supported phone and tablet, enter picture-in-picture from a playing
solo video. Check captions, rotation, expansion without a second launch,
dismissal and sign-out. Verify ordinary Home still pauses without pinning,
and that disabling picture-in-picture in Android settings leaves full-screen
playback usable.
- Package IDs:
  `blue.mariner.mariner` (mobile) and `blue.mariner.mariner.tv` (TV).

## Signing and secrets

Before the first publication, create a protected GitHub environment named
`android-release`. Restrict it to `main` and approved version tags and
require reviewer approval. Configure these values there, never in source:

| Kind | Name | Value |
|---|---|---|
| Secret | `ANDROID_KEYSTORE_BASE64` | Single-line Base64 of the release keystore |
| Secret | `ANDROID_STORE_PASSWORD` | Keystore password |
| Secret | `ANDROID_KEY_ALIAS` | Release key alias |
| Secret | `ANDROID_KEY_PASSWORD` | Private key password |
| Variable | `ANDROID_CERT_SHA256` | SHA-256 fingerprint from the trusted signing certificate, with or without colons |
| Secrets | `PLAY_KEYSTORE_BASE64`, `PLAY_STORE_PASSWORD`, `PLAY_KEY_ALIAS`, `PLAY_KEY_PASSWORD` | Separate Play upload keystore and credentials |
| Variable | `PLAY_CERT_SHA256` | Upload certificate fingerprint |
| Variable | `STORE_RECIPIENT_CERT_BASE64` | Base64 of the public RSA `archive.pem`; keep `archive.key` offline |

Use the established distribution key for upgrades. For a first release,
record ownership and keep an encrypted offline backup before provisioning
the environment. The workflow never generates a production identity.
Missing credentials or an unexpected signer stop publication. To verify a
download, fetch all three APKs, the SBOM, certificate text and checksum file
into one directory:

```sh
sha256sum --strict -c SHA256SUMS
"$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --print-certs mariner-mobile-v1.0.0-rc.1.apk
```

Compare the reported certificate SHA-256 with the independently recorded
fingerprint. The Play upload key and Play-managed app signing key may differ.

- Never commit keystores, `local.properties`, signing passwords, service
  credentials or upload keys.
- Release signing configuration comes from CI secrets or an ignored local
  properties file; local signing state must not be written into tracked build
  files.
- `scripts/verify/release-build.sh` builds unsigned release artifacts for
  mobile and both TV flavors, including the two Play bundles.

## Privacy and permissions

- On Android 17 and later, test LAN server connection after granting,
  denying and revoking local-network permission. Check that Internet-only
  sign-in and existing mobile downloads remain usable without that grant.
- Check the named TV banner and launcher icon in each storefront. On Fire TV,
  test system media buttons, audio interruptions, seeking and cleanup on Back.
- Both TV release manifests are checked against `scripts/verify/tv-manifest.py`.
  Review each changed permission, provider, startup initializer, receiver or
  service with its owning feature. Offline downloads, Room and WorkManager
  belong to mobile; TV does not request boot or foreground-service access.

- No tracking SDK, advertising SDK or analytics dependency is present. Any
  addition requires a new ADR and a privacy review.
- Both manifests disable automatic backup and device-transfer extraction
  (`allowBackup="false"` with `backup_rules.xml` and `data_extraction_rules.xml`)
  so encrypted session data and offline copies do not leave the device through
  backups.
- Self-hosted cleartext HTTP is explicitly allowed for LAN servers; the sign-in
  surface must warn on non-local plain HTTP addresses. Keep cleartext support
  documented in the Play data-safety and review notes.
- Every Android runtime permission requires an in-context explanation and a
  localized rationale string in `localization/catalog.json` before it ships.
- Review the Play data-safety form and Amazon privacy disclosures before each
  submission; do not claim features or data use that the build does not have.
- Keep dependency licenses and `NOTICE` current before distribution.
  Verify both TV APKs contain `assets/licenses/nayuki-qrcodegen.txt`. Scan the
  sign-in QR with a phone and check it opens the displayed address, including
  any server mount path, without filling in the separate approval code.

## Release checklist

1. Run `bash scripts/verify.sh --all` on the release commit; every gate,
   including `release-build`, must pass.
2. Confirm the version code increases monotonically per store and the version
   name matches the release record.
3. Review the privacy and permissions sections above, store metadata,
   screenshots and localized app strings (`python3 scripts/localization/generate.py --check`).
4. Build signed artifacts from a clean tag or clean checkout with secrets
   supplied by environment or CI; keep keystores and credentials out of git.
5. Smoke-test the release artifact on phone, tablet, Android TV and Fire TV
   targets, covering the manual checks in the sign-off table and the mobile
   session, sign-out and upgrade protocol below; archive the signed artifacts
   and mapping files in restricted storage.
6. Record the release commit, tool versions, version code and notable changes
   in `CHANGELOG.md` and the release record.

## Physical device sign-off

Record model, OS, server revision, network, candidate build, tester, date,
pass/fail and redacted evidence for each row. Block release on unexplained
crashes, data loss, account isolation failures or missing coverage.

| Hardware | Required checks |
|---|---|
| Phone on oldest supported Android and current Android | Fresh install and upgrade over previous build; saved server address, session restore, encrypted persistence, signed-in Home/destination state survives Activity recreation and clears on pop/sign-out/account switch, cleartext HTTP warning, HTTPS, direct/HLS playback, subtitles, offline copy purge; run the mobile session, sign-out and upgrade protocol below. Solo HLS recovery: background during Ready (playing or paused) stops the active reader, final-saves progress and parks playback, while background during Loading parks the resolved start position without a final save; foreground remains paused, explicit Play starts a fresh reader with a new `client_session_id` at the retained position (the server may reuse a session ID), repeated background/close and parked seek stay idempotent, subtitle choice survives rebuild, and account switch/sign-out or in-flight starts never leak old reader cleanup to the new account; on the real server verify stale DELETE isolation (a delayed DELETE from an old reader, including a reused server session ID with a different `client_session_id`, does not detach replacement playback), repeat rapid pause/resume cycles, and run multiple concurrent readers (for example on two devices), confirming none are prematurely reaped, leaked or detached by another reader's cleanup. Watch parties: lobby join/ready/start, live shared playback sync, chat/reactions, shared burn-in subtitles, background pause and foreground resync, leave on close, viewer live refresh. Discovery breadth: favorites toggle/list, collection create/rename/delete/add/remove picker, smart-playlist editor/live preview/save/delete, localized genres/open-tail labels and person detail credits. Account/onboarding: profile rename persistence across relaunch, password change wrong/expired behavior, watch stats, device rename/merge/revoke, session revoke/current protection, signed-in storage notice banner, modal first-run/manual welcome tour with Back and underlying block. Preferences/playback: preference write/reset/rollback, interface language with server-default locale boot and metadata refresh, next-up countdown/background/replay, finish navigation, resume prompt/background recovery, default volume and subtitle defaults including foreign-audio matching. Discovery polish: Browse/Favorites/Person-credit filters/sorts/chips/grid-list including 422 reset recovery, account-fenced lookups with retry, People role/sort/direction controls, Home watch party invitation eligibility/busy/error/navigation and favorites remove-vs-load-more paging consistency. Theme/artwork: server theme boot/catalog/selection/cache/sign-out reset/engine kill switch, light/dark/custom palette roles/contrast/localized built-in themes, remote artwork/headshots/season art/avatars with EXIF orientation/non-power-of-two caps/placeholders/transient retry, lazy avatar picker and TV Back ordering. |
| Tablet | Rotation, split screen, RTL, largest font scale, TalkBack, reduced motion, focus and touch target checks, including party lobby/live/chat sheets and reaction flyovers. |
| Android TV and Google TV | Remote focus/D-pad/center/Back behavior, leanback launcher banner and baseline manifest posture, fresh install/session restore/sign-out and typed notices, global dismissible signed-in notice outside Account, Home/Browse/Item/Show/Season/Search/Account navigation and focus restoration, direct/adaptive HLS playback with one-time fallback notice only while active (no HDR requested, delivered SDR), background/foreground policy (active resumes, paused restores paused, failed/ended preserved), progress/completion writes and sign-out/session cleanup. TV subtitles/burn-in are not implemented and are not part of TV sign-off. |
| Fire TV | Amazon flavor install, remote navigation/focus/Back, leanback launcher, session restore/sign-out/global notice, direct/HLS playback (no HDR). |
| Real Mariner server | Oldest supported server deployment and current release; auth headers, redirects, contract-compatible DTOs, media and progress writes. Mobile solo HLS: explicit Play starts a fresh HLS reader with a per-attempt `client_session_id` at the retained position (the server may reuse a session ID), reader retention/cleanup matches active readers, delayed or stale DELETE requests for old readers (including reused server session IDs) do not detach replacement playback, repeated rapid pause/resume cycles and multiple concurrent readers do not cause premature reaping, reader leaks or 404s, and account switch/sign-out or in-flight starts prevent old-account cleanup from running against a different account. Downloads: active preparation polling, cancel/retry/delete, original-only options messaging, offline local start/resume/progress persistence with server backoff, current-account local-only sign-out purge, pending-purge retry/dismiss and no server-side download deletion on sign-out. Player extras: subtitle list/search/preview/download/delete, custom WebVTT overlay timing at direct resume/non-zero HLS anchors/reanchors, burn-in HLS track selection, markers/chapters/skip windows and polling, trickplay manifest/sprite 404 self-heal and thumbnail crop bounds, next-up missing guard/timeout/context/navigation, and background lifecycle while subtitle management is open. Watch parties and live events: party discovery/Home spotlight/ItemDetail Start and Join actions, lobby seats/presence/ready gate/join-live confirmation/leave, shared HLS live playback with transport sync/seek hold/404 re-mint recovery/natural end, paced chat and reactions, shared burn-in subtitle selection/expiry, background pause/resync without leaving, reliable leave after navigation, viewer SSE invalidation refresh, and 45s SSE keepalive timeout/Last-Event-ID/Retry-After behavior. Discovery breadth: favorites add/remove/list, collections create/rename/delete/membership picker for items and shows, smart-playlist rule editor/lookups/live preview/save/delete, localized genres and open-tail provider labels, people list and resilient person detail credits. TV: contract DTOs, malformed/unsafe IDs mapped to localized typed errors without crash, HLS session validation/cleanup, 503 start retry and playlist readiness, HLS reanchor duration/progress/completion, and SDR/no-HDR delivery with no subtitle/HDR notice. |

### Playback sync and recovery

- On mobile and TV, complete a title on another device and confirm an old
  progress save cannot reopen it. Replay intentionally and replace an HLS
  reader. Confirm one launch per start and release all owned readers.
- On mobile, upgrade with existing downloads, disconnect, resume from Home,
  finish playback and restart the app. Reconnect and verify completion on
  another device when the original revision still matches. Repeat after a
  remote reset and verify the reset survives. On legacy servers verify local
  resume and normal online playback separately.
- Disconnect a party guest, pause as host and reconnect the guest without
  sending another event. Verify the guest remains paused.

### Mobile session, sign-out and upgrade protocol

Run these checks on the oldest supported and current Android phone targets with
a real server, using airplane mode or a disabled network where noted:

- **Upgrade restoration:** On the previous candidate build, sign in, remember
  the server address, save an offline copy and leave a resume position. Install
  the new build over it without clearing app data. Confirm the saved server and
  encrypted session restore without re-entering credentials, the offline copy
  and resume state remain usable, and Activity recreation preserves signed-in
  Home/destination state.
- **Sign-out confirmation and local-only removal:** In Account > This device,
  tap Sign out. Confirm the dialog states that downloaded media on this device
  is removed while the server library and downloads are not deleted. Cancel,
  Back and tapping outside dismiss without signing out; repeated confirm taps
  submit once. While the dialog is open, an account switch or loss of the
  signed-in profile clears it without signing out, and reopening requires a
  fresh confirmation. Confirming signs out local-first: the local encrypted
  session clears and the app returns to Login, downloaded copies for the
  signed-out account are removed from this device while other accounts' copies
  are untouched, an authenticated logout is attempted as best-effort, and no
  server download DELETE request is sent.
- **Offline and interrupted cleanup:** With the network disabled, sign out and
  confirm local session clear, removal of the signed-out account's downloaded
  copies and return to Login complete without network access. Force or simulate
  a failed local purge and confirm the signed-out maintenance notice appears,
  the pending marker is persisted, and retry completes cleanup and clears the
  notice; also confirm a relaunch retries pending cleanup without resurrecting
  old account copies before it completes.
- **Keystore trace protocol:** On a debug or method-traceable physical-device
  build, capture a method or CPU trace while signing in, cold-restoring and
  signing out. Confirm Android Keystore key lookup/creation and AES-GCM
  encrypt/decrypt run off the main thread on the worker dispatcher, and no
  session token, device token or password appears in logcat, saved instance
  state, traces or plaintext storage; the app-private session record holds only
  ciphertext and non-secret preference keys. Corrupt an encrypted record and
  confirm the app clears the matching record and returns to signed out without
  crashing or showing a restore notice. If a temporary Keystore access failure
  can be reproduced, confirm restore leaves no active session or credentials,
  preserves the stored record, shows the typed restore failure notice, and
  retry restores the session after access succeeds; do not infer provider
  behavior or key absence from injected JVM failures. Record trace type, device,
  OS, build and redacted evidence only; never include tokens, server addresses
  or private media titles. JVM tests use an injected key provider or the
  in-memory test Keystore, so the real Android Keystore is checked only by this
  trace.
- **Stale read safeguards:** Compare-and-remove, encrypted-session pending-clear
  recheck and non-cancellable local clear work are owned by JVM tests. On
  device, confirm corrupt ciphertext is cleared on read without resurrecting a
  session, and account switch never shows the previous account's session or
  downloads.

### Mobile Home and navigation manual checks

Use the installed candidate build on compact phone, phone in landscape and
tablet: confirm the bottom navigation bar on compact widths and the persistent
rail at 600dp or more expose Home, Search, Library, Downloads and Account.
Confirm switching tabs retains each tab stack, search query, filters and scroll
position; reselecting the active destination pops it to its root or scrolls to
top; Back pops the active stack then returns to Home; and the selected
destination and stacks survive rotation and saved-state recreation while
sign-out and account switch clear them. Confirm the Library hub shows server
libraries and Favorites, Collections, Smart playlists, Genres, People and
Watch parties, and that a Home library opens Library Browse. Confirm Home
shows a visible Refresh action (disabled while loading or already refreshing),
no More sheet and no redundant masthead Search/Account/More controls, and
primary tab roots have no back arrow. On a Home load error, confirm Try again,
direct Downloads and maintenance notices remain usable. Confirm full-screen
playback and live parties hide the bar or rail and return to the originating
stack, and that Home and Library issue one `/home` request on cold start.
Verify media order and the leading section, Watch together spotlight or
invitation and Libraries placement, compact scrolling to the full leading card
and next section, RTL/large font and TalkBack behavior, touch targets and
detail return restoring feed position. Automated Robolectric Compose tests
cover test-harness reachability only; installed-device layout, scrolling, touch
and accessibility checks remain manual sign-off.

TV intentionally does not request HDR; delivered SDR is expected and no
delivered-mode/tone-map notice is implemented. TV subtitles/burn-in, markers,
trickplay, next-up/autoplay, resume prompt/preferences/volume, account management
beyond sign-out, offline downloads, collections/genres/people/smart playlists,
parties, music/album UX and runtime interface language are deferred TV scope and
must not be treated as TV release requirements in M10. Remote artwork, avatars
and server theme runtime landed for TV in M12 and should be included in TV
smoke checks (light/dark/custom theme contrast, EXIF artwork orientation,
lazy avatar picker focus and Back ordering).

Simulator and debug checks do not prove signing, store processing, TV remote
behavior or device playback; manual checks remain release requirements.

TV Home manual checks apply across Android TV, Google TV and Fire TV:
confirm the cinematic backdrop hero shows a legible scrim, title, concise
metadata, progress and remaining time when present, Resume/Play and Details,
and that Resume/Play opens playback and Details opens the existing item or show
route; confirm Back from detail or playback restores focus to the same hero
action or shelf card by identity. Rapid D-pad/center/Back on the lazy shelves
keeps deterministic hero, shelf and Refresh movement, horizontal same-shelf
moves preserve vertical position, refresh focus survives background updates,
and late Home data never steals deliberate rail focus. Check missing artwork
falls back to Port Light, long titles wrap without clipping, RTL and 150% text
stay inside the 5% safe edges with the first shelf visible, focus rings remain
visible when system animations are off, and artwork requests stay bounded to
composed shelves and cards as they enter view while scrolling (with the
promoted hero card requested once).

TV playback manual checks apply to both stores: the Play Store build on
Android TV and Google TV, and the Amazon build on Fire TV. Start direct and
HLS playback, leave the remote untouched for 30 seconds and confirm the video
continues advancing unobstructed with controls hidden, then reveal with a
direction, Center and Enter and confirm focus returns to play/pause without
activating another control. Verify media play/pause, rewind and fast-forward
keys act while hidden and reveal controls, held keys do not repeat toggles,
Back exits from either state, and the onscreen Close button is available only
after controls are revealed. Confirm that controls remain visible while
paused, buffering, ended, failed or scrubbing with slider seek and indefinitely
with touch exploration enabled, and that system accessibility timeouts extend
the idle interval otherwise. Confirm direct-to-HLS fallback reveals its notice
for a readable interval before hiding. Record physical-device model, TV OS,
build flavor, server revision, network and pass/fail evidence for each store.

## Crash triage and rollback

1. Collect the crash report, affected build, version code, Android/TV OS and
   device model; keep tokens, server addresses and private media titles out of
   reports.
2. Symbolicate using the archived mapping file and group crashes by stack,
   build and frequency; reproduce on matching hardware where possible.
3. For a bad beta or staged rollout, halt distribution, pause rollout where
   possible and direct testers to a still-valid compatible previous build if
   safe. Installed apps are not downgraded remotely.
4. Fix forward on a branch with a regression test, bump the version code and
   repeat verification and upgrade checks from the affected version.
5. Never ask users to delete app data or reinstall as the only rollback;
   persistence and offline data must migrate forward compatibly.
