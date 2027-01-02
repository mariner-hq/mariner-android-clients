# Architecture decisions (ADR series)

Read the founding premise first, then ADR-009 (*Documentation and ADR discipline*), then the ADRs whose **Area** matches the task, plus any ADR named in the task description. ADRs with `status: policy` are binding judgment rules but are not machine-enforced.

The table below is generated from the ADRs' front-matter by `python3 scripts/adr/adr.py index --write`; never edit it by hand.

| ADR | Title | Area | Status | Enforcement |
|---|---|---|---|---|
| [founding premise](founding-premise.md) | Mariner for Android is pre-1.0: quality, architecture and no breaking changes | process | accepted | `premise.sh` |
| [ADR-000](000-toolchain-and-gradle.md) | Kotlin, Gradle wrapper and version catalog are pinned by the repository | process | accepted | `adr-000.sh` |
| [ADR-001](001-one-repo-shared-core-and-platform-shells.md) | One repository with shared core modules and separate mobile and TV shells | android | accepted | `adr-001.sh`, `release-build.sh` |
| [ADR-002](002-networking-boundary-and-openapi-contract.md) | Networking has one boundary and DTOs follow the server OpenAPI contract | core | accepted | `adr-002.sh`, `AuthInterceptorTest.kt`, `ServerScopeTest.kt` |
| [ADR-003](003-session-and-credentials.md) | Session state has one owner and secrets live only in encrypted storage | core | accepted | `adr-003.sh`, `AesGcmSessionCipherTest.kt`, `EncryptedSessionPersistenceTest.kt`, `SessionStoreSignOutFenceTest.kt` |
| [ADR-004](004-testing-is-mandatory.md) | Testing is mandatory and uses JUnit4-compatible Android tooling | process | accepted | `adr-004.sh` |
| [ADR-005](005-design-tokens-and-localization.md) | Design tokens are the only source of colour and UI strings are localizable | ui | accepted | `adr-005.sh` |
| [ADR-006](006-code-organisation-and-kotlin-safety.md) | Code organisation and Kotlin safety rules | process | accepted | `adr-006.sh` |
| [ADR-007](007-dependencies-require-justification.md) | Dependencies require justification and a compatible license | process | accepted | `adr-007.sh` |
| [ADR-008](008-verification-is-change-scoped.md) | Verification is change-scoped and every gate is independently runnable | process | accepted | `adr-008.sh` |
| [ADR-009](009-documentation-and-adr-discipline.md) | Documentation and ADR discipline | docs | accepted | `adr-009.sh` |
| [ADR-010](010-offline-storage-is-account-scoped.md) | Offline storage is account-scoped and disposable | android | accepted | `adr-010.sh`, `OfflineStoragePathsTest.kt`, `OfflineDatabaseTest.kt` |
| [ADR-011](011-accessibility-and-platform-idioms.md) | Accessibility and native platform idioms | ui | policy | policy (not machine-enforced) |
| [ADR-012](012-accessible-typography-and-touch-targets.md) | Accessible typography and touch targets use shared semantic tokens | ui | accepted | `adr-012.sh`, `MarinerTypographyTest.kt` |
| [ADR-013](013-release-privacy-and-build-gates.md) | Release privacy, unsigned release builds and pinned CI gates | release | accepted | `adr-013.sh`, `release-build.sh` |
| [ADR-014](014-openapi-contract-manifest.md) | Client endpoints and DTO fixtures are verified against a checked-in OpenAPI manifest | core | accepted | `adr-014.sh`, `ContractManifestTest.kt` |
| [ADR-015](015-generated-localization-catalogues.md) | Localization resources are generated from one typed JSON source | android | accepted | `adr-015.sh` |
| [ADR-016](016-tv-verification-qr.md) | Generate TV sign-in QR codes locally from the verification address | android | accepted | `adr-007.sh`, `VerificationQrTest.kt` |
