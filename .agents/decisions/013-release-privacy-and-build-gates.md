---
id: 013
title: "Release privacy, unsigned release builds and pinned CI gates"
status: accepted
area: release
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-013.sh
  - scripts/verify/release-build.sh
---

# ADR-013: Release privacy, unsigned release builds and pinned CI gates

## Rule

1. **Release build gate.** `scripts/verify/release-build.sh` builds unsigned
   release artifacts for `app-mobile`, `app-tv` Play Store and `app-tv` Amazon.
   It is wired into `verify.sh` for app changes and under `--all`, and warnings
   are treated as failures in lint.
2. **CI matches local verification.** `.github/workflows/verify.yml` runs
   `bash scripts/verify.sh --all` for pushes to `main` and pull requests,
   requests read-only contents access, and pins every GitHub Action to a full
   commit SHA.
3. **Signing stays out of git.** Keystores, `local.properties`, passwords and
   signing environment values are never committed; release signing comes from
   CI secrets or local ignored configuration. `docs/release.md` is the release
   runbook covering Play Store, Amazon/Fire TV, privacy disclosures,
   localized permission strings, physical-device checks and rollback.
4. **Privacy and permissions.** No tracking SDK or analytics dependency is
   added without a new ADR. Every Android permission has an in-context
   explanation and a localized rationale string; the Play data-safety answers
   and privacy posture are reviewed before each store submission.
5. **Upstream contract drift.** A scheduled/manual workflow compares the
   pinned OpenAPI manifest against server `main` and reports the server
   revision and spec digest without writing to the repo.
6. **Explicit publication.** Only a version tag or an explicit publish
   dispatch for the current `main` commit may release APKs. The release
   workflow calls the local Verify workflow, checks package and version
   identity, and signs in a separate environment. Only the publication
   job may write repository contents. RC tags produce prereleases.

## Enforcement

- `scripts/adr/guards/adr-013.sh` -- checks the release gate wiring, CI
  read-only permissions, pinned action SHAs, `--all` invocation, upstream
  drift workflow, release runbook sections, tag and APK checks, publication
  triggers and privacy baseline. Same-commit local calls to Verify are allowed.
- `scripts/verify/release-build.sh` -- compiles every release variant unsigned.

## Consequences

- Release configuration failures are caught on every app change and in CI
  before store upload. GitHub publication and store submission are separate.
