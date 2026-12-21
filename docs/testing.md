# Testing and verification

## Test strategy

- Pure Kotlin logic (server address normalization, JSON configuration, session
  state, playback source selection) runs as JVM unit tests with JUnit4.
- Android-backed logic (Room database, resources) uses Robolectric on the JVM.
- Coroutines and flows are tested with `kotlinx-coroutines-test` and Turbine.
- Network boundary tests use MockWebServer when HTTP endpoints land.
- Compose UI tests cover screen behavior as screens land. Emulator
  instrumentation is a later gate and never replaces JVM tests.
- Prefer fakes and test doubles over mocking frameworks. No disabled, skipped
  or focused tests.

Every behavior change adds or updates tests. Test source directories exist in
every module so the pattern has one obvious home.

## ADR guards

- Check: `python3 scripts/adr/adr.py check`
- Regenerate index: `python3 scripts/adr/adr.py index --write`
- Run all guards: `bash scripts/adr/run-guards.sh`

Guards cover the Gradle toolchain and wrapper, module boundaries, networking
isolation, session ownership, test directories, design tokens (Kotlin and XML),
locale scaffolding, RTL, Kotlin safety and package naming, verification wiring,
documentation/ADR hygiene and account-scoped offline isolation.

## Verification gates

`bash scripts/verify.sh` runs applicable gates based on changed paths against
`HEAD` (including staged and untracked files). Every gate is independently
runnable:

| Gate | Command | Covers |
|---|---|---|
| `guards` | `bash scripts/verify/guards.sh` | ADR checks and static guards |
| `lint` | `bash scripts/verify/lint.sh` | ktlint and Android lint |
| `unit-test` | `bash scripts/verify/unit-test.sh` | `./gradlew test` across modules |
| `assemble-mobile` | `bash scripts/verify/assemble-mobile.sh` | `:app-mobile:assembleDebug` |
| `assemble-tv` | `bash scripts/verify/assemble-tv.sh` | both `app-tv` debug flavors |

Flags: `--all`, `--only=a,b`, `--skip=a,b`, `--scope=core|app|docs|all`,
`--base=<ref>`, `--list`.

A task is not done until applicable gates pass. Never disable a check to
silence a warning; fix the violation or amend the ADR and guard together.

## CI

`.github/workflows/verify.yml` runs on `ubuntu-latest` with Temurin JDK 25,
installs Android platform 37.2 and build-tools 37.0.0, validates the Gradle
wrapper and runs `bash scripts/verify.sh --all`. Emulator instrumentation is
not yet part of CI.
