# Contributing to Mariner for Android

Thanks for considering a contribution. Mariner is a long-term, single-maintainer
project opening its doors to outside contributions. Read
[`.agents/decisions/README.md`](.agents/decisions/README.md) and
[`docs/architecture.md`](docs/architecture.md) before making architectural
changes.

## Licensing

Mariner is dual-licensed under MIT and Apache-2.0. Both license files live at
the repository root. There is no Contributor License Agreement: you keep the
copyright to your contribution and license it under the same MIT/Apache-2.0
terms.

By submitting a pull request, you agree that your contribution is licensed
under those terms.

## Android RC integration

Maintainers integrating Android RC checkpoints run `bash scripts/verify.sh --all`
locally and publish the tested tree directly to `main`.
Use a signed fast-forward update and verify the parent and tree afterward.
Ordinary pushes run verification only. The maintainer provisions the protected
signing environment with `./scripts/release/setup.sh`.

Change both `mariner.versionName` and `mariner.versionCode` in
`gradle.properties` for a new release. Follow the [release guide](docs/release.md)
to rehearse signing or publish a specific `main` commit.

## Upgrading Gradle

Update `distributionUrl` and `distributionSha256Sum` together in
`gradle/wrapper/gradle-wrapper.properties`. Match the binary ZIP hash on
[Gradle's release page](https://gradle.org/release-checksums/) against the
distribution URL with `.sha256` appended. Verify the wrapper JAR against its
separate published checksum. Run `./gradlew --version` with a fresh temporary
`GRADLE_USER_HOME` so the wrapper verifies a new download.

## Before opening a pull request

1. Search existing issues and pull requests before starting work.
2. Keep changes focused. Do not mix unrelated refactors with feature work.
3. Follow the code style and architecture conventions in
   [`AGENTS.md`](AGENTS.md) and the ADRs.
4. Add or update tests for new behavior and bug fixes.
   Keep reusable setup in internal `*Fixture.kt` or `*Fixtures.kt` files
   under `src/test` (ADR-004).
5. Run `bash scripts/verify.sh` before opening a pull request. The scoped gates,
   including the `lint` gate's ktlint and Android debug lint coverage for the
   mobile shell, both TV flavors and all six Android core modules (`api`,
   `offline`, `design`, `playback`, `session`, `testing`), are documented in
   [`docs/testing.md`](docs/testing.md). TV dependency changes also require
   checking the merged release manifests with `bash scripts/verify/release-build.sh`.
6. To run the app locally, use `./scripts/dev.sh` (or `tv` / `amazon`) as
   described in the [README quickstart](README.md#quickstart).
7. Keep documentation in sync with behavior and tooling changes.
8. Report security vulnerabilities privately as described in
   [SECURITY.md](SECURITY.md), never in a public issue.

## Project references

- Server and API contract: [mariner-hq/mariner](https://github.com/mariner-hq/mariner)
  and [`openapi/spec.json`](https://github.com/mariner-hq/mariner/blob/main/openapi/spec.json)
- User documentation: [mariner-docs](https://github.com/mariner-hq/mariner-docs)
- Community standards: [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)

## Pull requests

Describe the problem, the approach and how you verified the change. Include
screenshots or logs for UI and playback changes, with credentials, server
addresses and private media details redacted.
