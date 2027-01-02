# Mariner for Android -- Agent Instructions

## Founding premise (read first)

Read `.agents/decisions/founding-premise.md` before anything else. The Android
clients are **pre-1.0, with a shared server contract**:

- **No breaking changes between releases** -- existing sign-in flows, saved
  sessions, supported server versions and public behavior stay compatible.
  Extend additively and use a versioned path for real breaks.
- **Every line of code is judged on code quality and architecture above all.**
- **Pre-1.0 is not permission to cut corners.**

The governing server contract lives in `mariner-hq/mariner`:
<https://github.com/mariner-hq/mariner> (OpenAPI at
<https://github.com/mariner-hq/mariner/blob/main/openapi/spec.json>).
This repository adapts to the server, never the reverse. Never invent a server
endpoint, DTO field, error code or behavior: read the server source/spec or ask.
Write `// NOT FOUND; needs human confirmation` when blocked.

## Repo structure

```
app-mobile/                 Phone and tablet app shell (Compose + Hilt)
app-tv/                     Android TV, Google TV and Fire TV shell (Compose for TV, store flavors)
core/api/                   Only networking boundary: Retrofit, OkHttp, JSON, typed errors, server scope, retry policy, endpoint catalog
core/session/               Session state and Android Keystore encrypted persistence
core/playback/              Media3/ExoPlayer playback boundary and source models
core/offline/               Server/account-scoped Room offline index, safe paths, WorkManager boundary
core/design/                Mariner palette, theme, semantic typography/spacing/radius and Port Light assets
core/testing/               Shared test rules and test helpers
build-logic/                Gradle convention plugins for Android modules
localization/catalog.json   Single source for generated app string resources (ADR-015)
gradle/libs.versions.toml   Single dependency and plugin version catalog
scripts/dev.sh              One-command debug build, dev AVD, install, launch and preview
scripts/verify.sh           Scoped verification orchestrator (ADR-008)
scripts/verify/*.sh         Independently runnable gates
scripts/adr/adr.py          ADR format, index and enforcement checker
scripts/adr/guards/*.sh     Executable ADR guards
scripts/contracts/          OpenAPI manifest generator, mutation tests and fixtures
scripts/localization/       Localization resource generator and tests
.agents/decisions/          ADRs and generated index (README.md); read README first
docs/                       Architecture, testing and release documentation
```

## Toolchain

- **JDK 25 LTS** (Temurin) to run Gradle; Java compile target 17.
- **Android SDK** with platform 37.2 and build-tools 37.0.0.
- **Gradle 9.x** through the committed wrapper (`./gradlew`). For upgrades,
  follow the distribution checksum procedure in `CONTRIBUTING.md`.
- **Kotlin** through AGP 9 built-in Kotlin; do not apply `kotlin-android`.
- **Compose** for mobile UI; **Compose for TV** for TV UI.
- **Hilt** for dependency injection; **Room** and **DataStore** for local data;
  **WorkManager** for background work; **Media3/ExoPlayer** for playback;
  **Retrofit/OkHttp/kotlinx.serialization** at the networking boundary.

Commands:

- Verify (auto-scoped): `bash scripts/verify.sh`
- Full gate: `bash scripts/verify.sh --all`
- Unit tests: `./gradlew test`
- Lint: `bash scripts/verify/lint.sh` (ktlint and Android debug lint for the mobile shell, both TV flavors and all six Android core modules: `api`, `offline`, `design`, `playback`, `session`, `testing`)
- Local dev app (build, dedicated AVD, install preserving data, launch and Wayland scrcpy preview): `./scripts/dev.sh [mobile|tv|amazon]` (`--help` for details)
- Build mobile: `./gradlew :app-mobile:assembleDebug`
- Build TV: `./gradlew :app-tv:assemblePlaystoreDebug :app-tv:assembleAmazonDebug`
- Release build: `bash scripts/verify/release-build.sh`
- Localization: `python3 scripts/localization/generate.py` (edit `localization/catalog.json` first)
- Contract manifest: `python3 scripts/contracts/refresh_openapi_manifest.py --spec PATH --check`
- ADR check: `python3 scripts/adr/adr.py check`
- ADR index: `python3 scripts/adr/adr.py index --write`
- Guards only: `bash scripts/adr/run-guards.sh`

## Before writing any code

1. Read `.agents/decisions/README.md` then the ADRs whose **Area** matches the
   task (process, core, android, ui, docs, release). Decisions are binding,
   including `status: policy` ones.
2. Read `docs/architecture.md` and `docs/testing.md` when touching networking,
   session, design tokens, tests or the harness.
3. Check the server OpenAPI spec and server source for any contract shape before
   writing models or client methods.
4. Pick the smallest complete change; keep existing public behavior intact.

## Conventions -- non-negotiable

### Kotlin and shared core

- Kotlin only. Kotlin coroutines and Flow for async work; state holders expose
  immutable UI state. Data access goes through repositories.
- `core:api` is the **only** networking boundary. Views and stores call typed
  async methods; never build API URLs or call OkHttp directly.
- DTOs mirror the server OpenAPI shapes additively. Unknown fields are ignored;
  decoding fixtures/contract tests cover every new or changed DTO.
- Bearer authentication only: `Authorization: Bearer <token>` and the
  server-issued `X-Mariner-Device` header, scoped to the configured server.
- Passwords are never persisted, logged or placed in saved state. Tokens live
  only in encrypted persistence. Preferences use DataStore.
- Typed errors (`MarinerError`), plain-language `errorDescription`; no raw
  protocol errors or tokens in UI text or logs.
- No `!!`, `lateinit` in production code, `TODO(`, raw `println` or swallowed
  exceptions. Tests use `assert`/JUnit assertions and fakes over mocking
  frameworks.
- Every behavior has JVM unit tests; Compose UI tests cover screen behavior as
  screens land. No disabled, skipped or focused tests. For shared setup in
  `src/test`, follow ADR-004's fixture naming rule.

### Apps and UI

- Feature code goes in a feature package/module; shared components live in
  `core:design` or a shared feature module. Never create `utils`, `helpers` or
  `common` packages.
- Compose only. Views coordinate and send intents; ViewModels/state holders own
  async state. UI state is immutable and collected lifecycle-aware.
- Styling uses `MarinerPalette` and `MarinerTheme` semantic tokens only. No raw
  colour literals outside `core:design`.
- Use Port Light for the mark/placeholder. Missing artwork shows the placeholder.
- File names are `PascalCase.kt` matching the primary type; hooks/scripts stay
  kebab-case.
- Accessibility: descriptive labels where ambiguous, readable touch targets,
  text scaling, RTL support and reduced motion as screens land.
- User-facing strings live in generated Android string resources from
  `localization/catalog.json`; no hardcoded UI strings in composables or shared
  models. Edit the catalog and run `python3 scripts/localization/generate.py`,
  never hand-edit generated `strings.xml` files.
- Use `MarinerTypography`, `MarinerSpacing`, `MarinerRadius` and
  `MarinerPalette` tokens; no raw typography, colour or spacing literals outside
  `core:design` (ADR-012). Minimum touch target is 48dp.
- No em dashes (ADR-009). Use commas, colons, parentheses or `--`.

### Project and dependencies

- `gradle/libs.versions.toml` is the single dependency and plugin catalog.
  Versions are pinned to stable releases; no dynamic versions.
- New third-party dependencies require an ADR and license review (ADR-007).
- Never commit `local.properties`, signing keys, keystores, `Local.xcconfig`-
  style secrets or credentials. Signing configuration comes from environment or
  CI secrets.
- Docs and infra changes update the owning doc (`docs/architecture.md`,
  `docs/testing.md`, `docs/release.md`, `README.md`) in the same change.
- New server endpoints or DTOs must be added to `MarinerEndpointCatalog`,
  `scripts/contracts/refresh_openapi_manifest.py` mappings and pointed at
  fixtures; refresh the manifest and commit it with the change (ADR-014).

## ADR format and tooling

Every ADR lives at `.agents/decisions/NNN-kebab-title.md` with YAML
front-matter (`id`, `title`, `status`, `area`, `date`, `enforced_by`) and
`## Rule` / `## Enforcement` sections, under 90 lines. The index at
`.agents/decisions/README.md` is generated -- never edit it by hand.

`enforced_by` must point at a real gate (an executable
`scripts/adr/guards/adr-NNN.sh`, a test-backed file, or a `scripts/verify/*.sh`
gate). A rule that cannot be mechanically checked must be `status: policy` with
`enforced_by: []` and an explicit note in `## Enforcement`. New architectural
rules need a new ADR plus a guard/test in the same change.

## How to verify your work

Run `bash scripts/verify.sh` after every change. It detects changed paths
against `HEAD` (including staged/untracked) and runs the applicable gates;
`--all` runs everything. Every gate is independently runnable from
`scripts/verify/`:

- `guards` -- ADR format/index/enforcement checks and static guards (always runs)
- `lint` -- ktlint and Android debug lint for the mobile shell, both TV flavors and all six Android core modules (`api`, `offline`, `design`, `playback`, `session`, `testing`) (warnings are errors)
- `unit-test` -- JVM unit tests across every module
- `assemble-mobile` -- debug build for `app-mobile`
- `assemble-tv` -- Play Store and Amazon debug builds for `app-tv`
- `release-build` -- unsigned builds and merged TV manifest checks (ADR-001).
  For permission or startup changes, follow `docs/release.md`.
- `--only=a,b`, `--skip=a,b`, `--scope=core|app|docs|all`, `--base=<ref>`, `--list`

A task is not done until applicable gates pass. Never disable a check or suppress
a warning to silence it: fix the violation, or change the guard in the same PR
with an ADR amendment.

## After completing a task

- Update `.agents/decisions/` if the architecture/rule changed; run
  `python3 scripts/adr/adr.py index --write`.
- Sync docs for the scope touched:
  - Core/app: `docs/architecture.md` for contract/layer changes; `docs/testing.md`
    for test/gate changes; `docs/release.md` for packaging/signing changes.
  - Harness: `AGENTS.md`, `CONTRIBUTING.md`, `docs/testing.md`.
  - User-facing behavior: `README.md`, and the server repo's user docs when
    available (not invented claims).
- Licensing/scaffolding: keep `LICENSE-MIT`, `LICENSE-APACHE`, `NOTICE`,
  `CODE_OF_CONDUCT.md`, `SECURITY.md` and `CHANGELOG.md` in sync with the
  project state.
- For Android RC work, run focused checks during iteration and
  `bash scripts/verify.sh --all` once per integration checkpoint. Report the
  gates that passed. Publish the exact verified tree directly to
  `main` with a signed, fast-forward commit. Check the remote parent, tree
  and signature. For signing, enrollment or publication read `docs/release.md`.
  The maintainer runs the interactive key setup. Require explicit approval
  before creating a release tag or publishing.
