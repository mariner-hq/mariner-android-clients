---
id: 000
title: "Kotlin, Gradle wrapper and version catalog are pinned by the repository"
status: accepted
area: process
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-000.sh
---

# ADR-000: Kotlin, Gradle wrapper and version catalog are pinned by the repository

## Rule

1. The Android project is a Gradle multi-module build using Kotlin DSL,
   `gradle/libs.versions.toml` as the single dependency and plugin version
   catalog, and a committed Gradle wrapper with the published distribution
   SHA-256 checksum.
2. AGP 9 built-in Kotlin is used; do not apply `org.jetbrains.kotlin.android`.
3. Build convention plugins live in the included `build-logic` build and own
   shared Android compile, SDK, Java target and test defaults.
4. Java compile target is 17. The build runs on JDK 25 LTS, and dependency
   versions are pinned from stable releases rather than dynamic versions.
5. No Dart, Flutter, or JS build tooling is added without a new ADR.

## Enforcement

- `scripts/adr/guards/adr-000.sh` checks the wrapper and checksum format, version catalog,
  `build-logic` build and absence of the legacy `kotlin-android` plugin.

## Consequences

- One command builds every app and library module; tool versions upgrade in one
  catalog change.
