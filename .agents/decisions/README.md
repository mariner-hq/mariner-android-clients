# Architecture decisions (ADR series)

Read the founding premise first, then ADR-009 (*Documentation and ADR discipline*), then the ADRs whose **Area** matches the task, plus any ADR named in the task description. ADRs with `status: policy` are binding judgment rules but are not machine-enforced.

The table below is generated from the ADRs' front-matter by `python3 scripts/adr/adr.py index --write`; never edit it by hand.

| ADR | Title | Area | Status | Enforcement |
|---|---|---|---|---|
| [founding premise](founding-premise.md) | Mariner for Android is pre-1.0: quality, architecture and no breaking changes | process | accepted | `premise.sh` |
| [ADR-000](000-toolchain-and-gradle.md) | Kotlin, Gradle wrapper and version catalog are pinned by the repository | process | accepted | `adr-000.sh` |
| [ADR-001](001-one-repo-shared-core-and-platform-shells.md) | One repository with shared core modules and separate mobile and TV shells | android | accepted | `adr-001.sh` |
| [ADR-002](002-networking-boundary-and-openapi-contract.md) | Networking has one boundary and DTOs follow the server OpenAPI contract | core | accepted | `adr-002.sh` |
| [ADR-003](003-session-and-credentials.md) | Session state has one owner and secrets live only in encrypted storage | core | accepted | `adr-003.sh` |
| [ADR-004](004-testing-is-mandatory.md) | Testing is mandatory and uses JUnit4-compatible Android tooling | process | accepted | `adr-004.sh` |
| [ADR-005](005-design-tokens-and-localization.md) | Design tokens are the only source of colour and UI strings are localizable | ui | accepted | `adr-005.sh` |
| [ADR-006](006-code-organisation-and-kotlin-safety.md) | Code organisation and Kotlin safety rules | process | accepted | `adr-006.sh` |
| [ADR-007](007-dependencies-require-justification.md) | Dependencies require justification and a compatible license | process | policy | policy (not machine-enforced) |
| [ADR-008](008-verification-is-change-scoped.md) | Verification is change-scoped and every gate is independently runnable | process | accepted | `adr-008.sh` |
| [ADR-009](009-documentation-and-adr-discipline.md) | Documentation and ADR discipline | docs | accepted | `adr-009.sh` |
| [ADR-010](010-offline-storage-is-account-scoped.md) | Offline storage is account-scoped and disposable | android | accepted | `adr-010.sh` |
