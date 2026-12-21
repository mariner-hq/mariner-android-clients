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
  playback     PlaybackMode, PlaybackSource, Media3/ExoPlayer boundary
  offline      OfflineDatabase (Room), OfflineDownloadEntity/DAO, OfflineStoragePaths,
               WorkManager sync boundary
  design       MarinerPalette, MarinerTheme, MarinerTypography, MarinerSpacing,
               MarinerRadius, Port Light assets
  testing      Shared test rules and dispatchers
build-logic/   mariner.android.application and mariner.android.library convention plugins
localization/  catalog.json source for generated app string resources
scripts/       verification, ADR guards, contract manifest and localization generators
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
  `item`, `show`, `season`, `seasonItems`, `search`. The pinned manifest
  covers 10 endpoints and 28 DTOs, including browse scope/request and detail
  credits/genres/seasons. Path parameters are escaped as single segments by
  `MarinerPathSegment`. No server endpoint or DTO is invented before the
  corresponding contract fixture lands.
  `MarinerEndpointCatalog` and the checked-in manifest at
  `core/api/src/test/resources/contracts/openapi-used.json` are verified by
  `ContractManifestTest` and the pinned Kotlin DTO parser; DTO models mirror
  the server OpenAPI document, and the hand-written boundary owns headers,
  retries, cancellation, streaming, downloads and error mapping.

## Design system and localization

`core:design` holds the `mariner-dark` palette tokens, Material 3 theme mapping,
XML colour and theme resources, `MarinerTypography`, `MarinerSpacing`
(including the 48dp minimum touch target), `MarinerRadius` and the Port Light
vector mark and app icon. Apps use `MarinerTheme`, `MarinerPalette` and shared
tokens; raw colour or typography literals belong only in `core:design`.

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
warning, inline errors and typed session notices. Read-only Home renders
loading/error/empty/loaded states with refresh, localized status errors, card
metadata and a Port Light placeholder; artwork URL presence is tracked so
missing-art labels are not shown for existing art, while actual image transport
remains a later milestone. Interactive controls respect 48dp targets,
accessibility semantics, large font scale and RTL.

M2 Discovery adds an auth-safe navigation shell with back-stack persistence,
Activity/ViewModel-owned destination stores retained across configuration
changes and cleared on sign-out/account switch. Home exposes Libraries and
card/search destinations. Browse lists library entries with server
cursor/offset paging and dedupe; Item, Show and Season detail render verified
metadata, credits, genres and seasons/episodes; Season keeps loaded metadata
with independent episode errors/retry; Search supports query fencing, paged
results, people (read-only in M2), suggestion retry and item destinations.
Genre keys map to localized labels with title-case fallback; detail screens
use Port Light placeholder heroes and safe HTTP(S) trailer links. Remote
artwork transport, people detail, Browse sort/filter parity and full
mutation/favorite flows remain deferred, as documented in the M2 PR.

## Offline storage

`core:offline` owns the Room database and download index with exported schemas,
keyed by normalized server key, account ID and item ID. `OfflineStoragePaths`
hashes server/account partitions into directories, sanitizes identifiers and
rejects any path escaping its owning root. WorkManager drives background
synchronization when the offline usage contract lands.

`core:session` owns the signed-in lifecycle. `SessionStore.signIn` validates
the address and credentials through `MarinerApiClient.login`, persists the
session using Android Keystore AES-GCM ciphertext in DataStore, remembers the
last successful server address as non-secret DataStore state, and exposes the
authenticated client for Home. `restore()` loads the cached session
optimistically, validates once with `GET /api/v1/auth/me`, clears on a 401 with
a typed `SessionNotice.SessionExpired`, and keeps the cached session usable
when the server is unreachable. Typed notices distinguish `SessionExpired`,
`SessionNotSaved`, `SessionRestoreFailed` and `SignOutClearFailed`.
`signOut()` clears local state before a best-effort server logout and writes a
non-secret pending-clear marker so a failed clear cannot resurrect the old
account offline; `handleUnauthorized()` owns contextual expiry. Authenticated
clients consult live session state so retained clients stop attaching headers
after sign-out, expiry or account switch. Async callbacks are fenced by a
monotonic generation so late work cannot resurrect a signed-out session.
`SessionModule` in `app-mobile` provides the production persistence,
preferences, store and gateway singletons.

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
