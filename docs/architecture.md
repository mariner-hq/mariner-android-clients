# Mariner Android architecture

## Modules and layers

```
app-mobile (phone / tablet, Compose + Hilt)
app-tv (Android TV / Google TV / Fire TV, Compose + Compose for TV dependency + Hilt, store flavors)
        |
        v
core/
  api          Retrofit/OkHttp boundary, MarinerJson, MarinerError, ServerAddress,
               AuthInterceptor, AuthCredentialsProvider
  session      Session, SessionPersistence, SessionStore (@Hilt-ready credential owner)
  playback     PlaybackMode, PlaybackSource, Media3/ExoPlayer boundary
  offline      OfflineDatabase (Room), OfflineDownloadEntity/DAO, WorkManager sync boundary
  design       MarinerPalette, MarinerTheme, typography, Port Light drawable
  testing      Shared test rules and dispatchers
build-logic/   mariner.android.application and mariner.android.library convention plugins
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
- **ADR-010** -- offline storage and background sync are account-scoped and
  isolated in `core:offline`.

## Server contract

The server owns the API and data contract. The client uses:

- `Authorization: Bearer <session-token>` for authenticated requests.
- `X-Mariner-Device` with the server-issued device token.
- `ServerAddress.normalize` before creating a Retrofit client, defaulting a
  scheme-less address to `http://`, preserving path prefixes and stripping
  query/fragment/trailing slashes.

The scaffold defines the boundary and typed errors only. No server endpoint or
DTO is invented before the corresponding API feature and contract fixtures
land. DTO models are generated or mirrored from the server OpenAPI document,
and the hand-written boundary owns headers, retries, cancellation, streaming,
downloads and error mapping.

## Design system and localization

`core:design` holds the `mariner-dark` palette tokens, Material 3 theme mapping,
XML colour and theme resources, typography scale and the Port Light vector mark
and app icon. Apps use `MarinerTheme`, `MarinerPalette` and the shared theme;
raw colour literals belong only in `core:design`.

Locale directories exist for `en` (default), `ar`, `de`, `es`, `fr` and `pt`,
with RTL support enabled in the app manifests. They are seeded with `app_name`
only; feature strings and a shared localization catalog/generator land with
the first features.

## Offline storage

`core:offline` owns the account-scoped Room database and download index with
exported schemas. Android Keystore-backed encrypted persistence for session
tokens is the required implementation behind `SessionPersistence`; the scaffold
ships the in-memory test implementation and the ownership boundary. WorkManager
drives background synchronization when the offline contract lands.

## Placeholder identifiers

Application IDs and namespaces use the placeholder domain
`https://mariner.blue`:

- mobile: `blue.mariner.mariner`
- TV: `blue.mariner.mariner.tv`
