---
id: 001
title: "One repository with shared core modules and separate mobile and TV shells"
status: accepted
area: android
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-001.sh
  - scripts/verify/release-build.sh
---

# ADR-001: One repository with shared core modules and separate mobile and TV shells

## Rule

1. Android phone/tablet, Android TV, Google TV and Fire TV live in this one
   repository.
2. `app-mobile` and `app-tv` are separate Android application modules with
   distinct namespaces and application IDs, because their manifests, inputs,
   launcher categories and store packaging differ.
3. Shared capabilities live under `core/*`: `api`, `design`, `offline`,
   `playback`, `session` and `testing`. App shells depend on core modules; core
   modules never depend on app shells.
4. Fire TV uses the `app-tv` module with separate `playstore` and `amazon`
   product flavors instead of a second TV codebase.
5. Shared user-interface features live in core or feature modules rather than
   being duplicated in both app shells.
6. Each shell packages the capabilities it uses. Mobile owns offline downloads.
   Neither TV store variant initializes WorkManager or packages the offline
   database. Review changes to TV permissions and startup initializers against
   the merged release manifests.

## Enforcement

- `scripts/adr/guards/adr-001.sh` checks required modules, app-to-core
  dependencies and that core modules do not depend on app modules.
- `scripts/verify/release-build.sh` checks both TV release manifests for
  permission and startup changes, including transitive dependencies.

## Consequences

- One build, version catalog, test suite and release process cover every
  Android form factor while TV and mobile shells stay native.
