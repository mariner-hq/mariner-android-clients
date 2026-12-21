---
id: 008
title: "Verification is change-scoped and every gate is independently runnable"
status: accepted
area: process
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-008.sh
---

# ADR-008: Verification is change-scoped and every gate is independently runnable

## Rule

1. `scripts/verify.sh` is the single entry point after every change. It detects
   changed paths against `HEAD` and runs applicable gates.
2. Each gate lives in `scripts/verify/` and runs standalone: `guards`, `lint`,
   `unit-test`, `assemble-mobile`, `assemble-tv`, `release-build`.
3. `--all` runs every gate; `--only=`, `--skip=`, `--base=`, `--scope=` and
   `--list` are supported. CI runs the same scripts.
4. A task is not done until applicable gates pass. Never disable a warning or
   check to silence it; fix the violation or amend the ADR and guard together.
5. Emulator instrumented tests are added as a separate later gate; JVM tests,
   lint, contract tests and debug assembly stay required now.

## Enforcement

- `scripts/adr/guards/adr-008.sh` checks the orchestrator, every declared gate,
  executable permissions and CI workflow alignment.

## Consequences

- Local verification stays fast and matches CI without hidden commands.
