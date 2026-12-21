---
id: 007
title: "Dependencies require justification and a compatible license"
status: policy
area: process
date: 2026-12-21
enforced_by: []
---

# ADR-007: Dependencies require justification and a compatible license

## Rule

1. AndroidX, Kotlin, Media3, Hilt, Retrofit/OkHttp and Kotlinx libraries are the
   approved baseline. They are declared only in `gradle/libs.versions.toml`.
2. A new third-party dependency requires an ADR explaining the need, the
   maintenance and security posture, the license compatibility with dual
   MIT/Apache-2.0, and the removed alternative.
3. GPL/AGPL dependencies and vendored binaries are not accepted under the dual
   license posture. No dependency may be added only for convenience.
4. Dependencies that expose tokens, execute remote content or add a rendering
   engine need explicit security review.

## Enforcement

- Policy rule, reviewed in dependency-changing pull requests. The version
  catalog and dependency justification are part of review; no automated guard
  can judge justification quality.

## Consequences

- The dependency surface stays small enough to audit and update on a release
  cadence.
