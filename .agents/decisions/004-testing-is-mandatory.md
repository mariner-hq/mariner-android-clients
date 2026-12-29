---
id: 004
title: "Testing is mandatory and uses JUnit4-compatible Android tooling"
status: accepted
area: process
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-004.sh
---

# ADR-004: Testing is mandatory and uses JUnit4-compatible Android tooling

## Rule

1. Every behavior change has automated tests covering the new behavior and
   relevant failure paths. Do not ship disabled, skipped or focused tests.
2. Unit tests use JUnit4-compatible Android tooling, Kotlin coroutine test
   utilities, Robolectric where Android resources are needed, Turbine for flows
   and MockWebServer for HTTP boundary tests. Prefer fakes over mocking
   frameworks.
3. Pure logic lives outside Android framework classes so it runs as a JVM unit
   test. ViewModels and stores expose testable state.
4. Compose UI tests cover screen-level behavior as screens land; emulator
   instrumentation is a later gate, not a replacement for JVM tests.
5. Share setup across suites in internal `*Fixture.kt` or `*Fixtures.kt`
   declarations under `src/test`. Only fixture files may omit `@Test`;
   every module must still contain runnable tests.

## Enforcement

- `scripts/adr/guards/adr-004.sh` checks module and suite test annotations,
  fixture naming and declarations, disabled tests and the verification gate.

## Consequences

- Fast JVM tests run on CI without an emulator, and every module has an obvious
  place for its tests.
